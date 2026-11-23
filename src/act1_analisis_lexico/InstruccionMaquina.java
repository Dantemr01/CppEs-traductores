package act1_analisis_lexico;

/**
 * Una instruccion del PROCESADOR OBJETIVO.
 *
 * El procesador para el que compila C++Es es una maquina de registros
 * llamada MV-Es. No es un procesador real: es un modelo con el conjunto
 * de instrucciones mas pequeno que permite ejecutar todo lo que el
 * lenguaje sabe expresar. Eso tiene dos ventajas para la practica: el
 * mapeo desde el codigo de tres direcciones se puede justificar
 * instruccion por instruccion, y el programa generado se puede ejecutar
 * de verdad (ver MaquinaVirtual).
 *
 * FORMATO DE CADA INSTRUCCION: 4 BYTES, SIEMPRE
 *
 *     byte 0   codigo de operacion
 *     byte 1   registro destino        (0 si la instruccion no usa)
 *     byte 2   operando, parte alta    \  direccion, valor inmediato
 *     byte 3   operando, parte baja    /  o numero de registro fuente
 *
 * Que todas midan lo mismo simplifica dos cosas a la vez: calcular la
 * direccion de cada instruccion (es su indice por cuatro) y decodificar
 * en la maquina virtual. Los procesadores RISC reales se disenan asi por
 * el mismo motivo.
 *
 * El operando de 16 bits da un espacio de direcciones de 64 KB, de sobra
 * para los programas que produce este compilador.
 */
public class InstruccionMaquina {

    /* ==============================================================
       CODIGOS DE OPERACION
       ============================================================== */

    /* --- Movimiento de datos --- */
    public static final int LOAD   = 0x01;   // Rd <- M[dir]
    public static final int LOADI  = 0x02;   // Rd <- inmediato
    public static final int STORE  = 0x03;   // M[dir] <- Rd
    public static final int MOVE   = 0x04;   // Rd <- Rs

    /* --- Aritmetica: Rd <- Rd op Rs --- */
    public static final int ADD    = 0x10;
    public static final int SUB    = 0x11;
    public static final int MUL    = 0x12;
    public static final int DIV    = 0x13;
    public static final int MOD    = 0x14;
    public static final int NEG    = 0x15;   // Rd <- -Rd

    /* --- Comparacion: Rd <- (Rd op Rs) ? 1 : 0 --- */
    public static final int CMPLT  = 0x20;
    public static final int CMPLE  = 0x21;
    public static final int CMPGT  = 0x22;
    public static final int CMPGE  = 0x23;
    public static final int CMPEQ  = 0x24;
    public static final int CMPNE  = 0x25;

    /* --- Logica --- */
    public static final int AND    = 0x30;
    public static final int OR     = 0x31;
    public static final int NOT    = 0x32;   // Rd <- !Rd

    /* --- Control de flujo --- */
    public static final int JMP    = 0x40;   // PC <- dir
    public static final int JZ     = 0x41;   // si Rd == 0, PC <- dir
    public static final int JNZ    = 0x42;   // si Rd != 0, PC <- dir
    public static final int CALL   = 0x43;   // apila PC+4 y salta
    public static final int RET    = 0x44;   // desapila PC

    /* --- Pila --- */
    public static final int PUSH   = 0x50;
    public static final int POP    = 0x51;

    /* --- Entrada y salida --- */
    public static final int READ   = 0x60;   // Rd <- teclado
    public static final int PRINT  = 0x61;   // imprime Rd
    public static final int PRINTS = 0x62;   // imprime la cadena en dir
    public static final int NL     = 0x63;   // termina la linea de salida

    /* --- Fin --- */
    public static final int HALT   = 0x70;

    /* ==============================================================
       MODOS DE OPERANDO

       El mismo campo de 16 bits significa cosas distintas segun la
       instruccion. El modo no se codifica: va implicito en el codigo de
       operacion, como en los procesadores reales.
       ============================================================== */
    public static final int SIN_OPERANDO = 0;
    public static final int DIRECCION    = 1;
    public static final int INMEDIATO    = 2;
    public static final int REGISTRO     = 3;

    private final int operacion;
    private int       registro;      // 0 = no usa registro destino
    private int       operando;
    private final int modo;

    /** Etiqueta del codigo intermedio a la que corresponde, si la hay. */
    private String etiqueta = null;

    /** Direccion que le asigno el mapa de memoria. Se rellena al final. */
    private int direccion = -1;

    /** Lo que esta instruccion traduce, para la columna de comentarios. */
    private String comentario = "";

    /** Marca del optimizador de mirilla. */
    private boolean eliminada = false;
    private String  motivo    = null;

    public InstruccionMaquina(int operacion, int registro, int operando,
                              int modo, String comentario) {
        this.operacion  = operacion;
        this.registro   = registro;
        this.operando   = operando;
        this.modo       = modo;
        this.comentario = (comentario == null) ? "" : comentario;
    }

    public int getOperacion() { return operacion; }
    public int getRegistro()  { return registro;  }
    public int getOperando()  { return operando;  }
    public int getModo()      { return modo;      }

    public void setRegistro(int r) { registro = r; }
    public void setOperando(int o) { operando = o; }

    public String getEtiqueta()          { return etiqueta; }
    public void   setEtiqueta(String e)  { etiqueta = e;    }

    public int  getDireccion()        { return direccion; }
    public void setDireccion(int d)   { direccion = d;    }

    public String getComentario()         { return comentario; }
    public void   setComentario(String c) { comentario = c;    }

    public boolean estaEliminada() { return eliminada; }
    public String  getMotivo()     { return motivo;    }

    public void eliminar(String motivo) {
        this.eliminada = true;
        this.motivo    = motivo;
    }

    /** true si la instruccion puede desviar el flujo. */
    public boolean esSalto() {
        return operacion == JMP  || operacion == JZ || operacion == JNZ
            || operacion == CALL || operacion == RET;
    }

    /** true si el operando es una direccion de codigo y hay que reubicarla. */
    public boolean saltaACodigo() {
        return operacion == JMP || operacion == JZ
            || operacion == JNZ || operacion == CALL;
    }

    /* ==============================================================
       CODIFICACION BINARIA
       ============================================================== */

    /** Los cuatro bytes que se escriben en el archivo ejecutable. */
    public byte[] codificar() {
        return new byte[] {
            (byte) (operacion & 0xFF),
            (byte) (registro  & 0xFF),
            (byte) ((operando >> 8) & 0xFF),
            (byte) (operando        & 0xFF)
        };
    }

    public String enHexadecimal() {
        byte[] b = codificar();
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < b.length; i++) {
            s.append(String.format("%02X", new Integer(b[i] & 0xFF)));
            if (i < b.length - 1) { s.append(' '); }
        }
        return s.toString();
    }

    /* ==============================================================
       IMPRESION
       ============================================================== */

    public static String nombreDe(int operacion) {
        switch (operacion) {
            case LOAD:   return "LOAD";
            case LOADI:  return "LOADI";
            case STORE:  return "STORE";
            case MOVE:   return "MOVE";
            case ADD:    return "ADD";
            case SUB:    return "SUB";
            case MUL:    return "MUL";
            case DIV:    return "DIV";
            case MOD:    return "MOD";
            case NEG:    return "NEG";
            case CMPLT:  return "CMPLT";
            case CMPLE:  return "CMPLE";
            case CMPGT:  return "CMPGT";
            case CMPGE:  return "CMPGE";
            case CMPEQ:  return "CMPEQ";
            case CMPNE:  return "CMPNE";
            case AND:    return "AND";
            case OR:     return "OR";
            case NOT:    return "NOT";
            case JMP:    return "JMP";
            case JZ:     return "JZ";
            case JNZ:    return "JNZ";
            case CALL:   return "CALL";
            case RET:    return "RET";
            case PUSH:   return "PUSH";
            case POP:    return "POP";
            case READ:   return "READ";
            case PRINT:  return "PRINT";
            case PRINTS: return "PRINTS";
            case NL:     return "NL";
            case HALT:   return "HALT";
            default:     return "???";
        }
    }

    /** El texto en ensamblador, sin direccion ni comentario. */
    public String enEnsamblador() {
        String nombre = nombreDe(operacion);
        String reg    = (registro > 0) ? ("R" + registro) : null;
        String op     = null;

        if (modo == DIRECCION) { op = String.format("0x%04X", new Integer(operando)); }
        else if (modo == INMEDIATO) { op = "#" + operando; }
        else if (modo == REGISTRO)  { op = "R" + operando; }

        /* STORE invierte el orden: primero el destino en memoria. */
        if (operacion == STORE) {
            return String.format("%-6s %s, %s", nombre, op, reg);
        }
        if (reg != null && op != null) {
            return String.format("%-6s %s, %s", nombre, reg, op);
        }
        if (reg != null) { return String.format("%-6s %s", nombre, reg); }
        if (op  != null) { return String.format("%-6s %s", nombre, op);  }
        return nombre;
    }

    /** La linea del listado: direccion, bytes, ensamblador y comentario. */
    public String comoLinea() {
        String dir = (direccion < 0) ? "        "
                                     : String.format("0x%04X", new Integer(direccion));
        String texto = String.format("%-8s %-11s  %-24s", dir, enHexadecimal(),
                                     enEnsamblador());
        return comentario.isEmpty() ? texto.trim()
                                    : (texto + "; " + comentario);
    }

    @Override
    public String toString() { return enEnsamblador(); }
}
