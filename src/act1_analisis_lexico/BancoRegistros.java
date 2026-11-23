package act1_analisis_lexico;

import java.util.ArrayList;

/**
 * ASIGNACION DE REGISTROS
 *
 * El codigo de tres direcciones supone que hay tantos temporales como
 * haga falta: t1, t2, ... t40. Un procesador real no tiene cuarenta
 * registros. La MV-Es tiene ocho, y uno esta reservado, asi que hay
 * siete para repartir entre todos los nombres del programa.
 *
 * LA IDEA: EL REGISTRO COMO CACHE
 *
 * Todo nombre tiene una direccion fija en memoria, que es donde vive de
 * verdad. Un registro no es su casa: es una copia temporal para operar.
 * El banco lleva, por cada registro, que nombre tiene copiado y si esa
 * copia esta SUCIA, es decir, si cambio y todavia no se ha escrito en
 * memoria.
 *
 *   - Si el valor que se pide ya esta en un registro, no se vuelve a
 *     cargar. Esa es la optimizacion que mas instrucciones ahorra.
 *   - Si no hay ningun registro libre, se DESALOJA el que lleva mas
 *     tiempo sin usarse (politica LRU), escribiendolo antes en memoria
 *     si estaba sucio.
 *   - En toda frontera de bloque basico se vuelcan los registros sucios
 *     y se olvidan las copias.
 *
 * Esto ultimo es obligatorio, no una precaucion: si una etiqueta puede
 * alcanzarse por dos caminos distintos, el compilador no puede saber
 * que habia en los registros al llegar, y suponerlo produciria codigo
 * incorrecto.
 */
public class BancoRegistros {

    /** R1..R7 se reparten; R8 queda para el valor de retorno. */
    public static final int PRIMERO  = 1;
    public static final int ULTIMO   = 7;
    public static final int RETORNO  = 8;
    public static final int TOTAL    = 8;

    private final String[]  nombreEn  = new String[TOTAL + 1];
    private final boolean[] sucio     = new boolean[TOTAL + 1];
    private final boolean[] fijado    = new boolean[TOTAL + 1];
    private final int[]     ultimoUso = new int[TOTAL + 1];

    private int reloj = 0;

    private final MapaMemoria mapa;
    private final ArrayList   salida;      // donde se emiten LOAD y STORE

    /* Estadisticas para el reporte */
    private int cargasEvitadas    = 0;
    private int desalojos         = 0;
    private int guardadosEvitados = 0;
    private int copiasAhorradas   = 0;

    public BancoRegistros(MapaMemoria mapa, ArrayList salida) {
        this.mapa   = mapa;
        this.salida = salida;
    }

    public int getCargasEvitadas()    { return cargasEvitadas;    }
    public int getDesalojos()         { return desalojos;         }
    public int getGuardadosEvitados() { return guardadosEvitados; }
    public int getCopiasAhorradas()   { return copiasAhorradas;   }

    public void contarCopiaAhorrada() { copiasAhorradas++; }

    /* ==============================================================
       FIJAR

       Mientras se traduce  t3 = a + b  hacen falta dos registros a la
       vez. Al pedir el segundo, el banco no debe desalojar el primero.
       Fijar un registro lo protege del desalojo hasta que la traduccion
       de esa instruccion termina.
       ============================================================== */

    public void fijar(int r)        { if (r >= PRIMERO && r <= ULTIMO) fijado[r] = true; }
    public void liberarFijados()    { for (int r = PRIMERO; r <= ULTIMO; r++) fijado[r] = false; }

    /* ==============================================================
       PEDIR UN REGISTRO CON UN VALOR DENTRO
       ============================================================== */

    /**
     * Devuelve un registro que contiene el valor de 'operando'.
     * Emite LOAD o LOADI solo si hace falta.
     */
    public int cargar(String operando, String comentario) {
        /* Caso 1: ya esta en un registro. Nada que emitir. */
        int r = registroQueTiene(operando);
        if (r > 0) {
            ultimoUso[r] = ++reloj;
            cargasEvitadas++;
            return r;
        }

        r = conseguirRegistro();

        /* Caso 2: es un literal. Va directo, sin pasar por memoria. */
        Integer literal = Literales.valorEntero(operando);
        if (literal != null) {
            emitir(new InstruccionMaquina(InstruccionMaquina.LOADI, r,
                   literal.intValue(), InstruccionMaquina.INMEDIATO, comentario));
            nombreEn[r] = null;          // un literal no es un nombre cacheable
            sucio[r]    = false;
            ultimoUso[r] = ++reloj;
            return r;
        }

        /* Caso 3: una cadena. El registro recibe su direccion. */
        if (Literales.esCadena(operando)) {
            int dir = mapa.direccionDeCadena(Literales.sinComillas(operando));
            emitir(new InstruccionMaquina(InstruccionMaquina.LOADI, r, dir,
                   InstruccionMaquina.INMEDIATO, comentario));
            nombreEn[r] = null;
            sucio[r]    = false;
            ultimoUso[r] = ++reloj;
            return r;
        }

        /* Caso 4: una variable o un temporal. Se carga de su direccion. */
        int dir = mapa.direccionDe(operando, categoriaDe(operando));
        emitir(new InstruccionMaquina(InstruccionMaquina.LOAD, r, dir,
               InstruccionMaquina.DIRECCION, comentario));
        nombreEn[r]  = operando;
        sucio[r]     = false;
        ultimoUso[r] = ++reloj;
        return r;
    }

    /**
     * Devuelve un registro destinado a CONTENER 'nombre'. No se carga
     * nada: el valor anterior no interesa porque va a sobrescribirse.
     */
    public int destino(String nombre) {
        int r = registroQueTiene(nombre);
        if (r <= 0) { r = conseguirRegistro(); }
        nombreEn[r]  = nombre;
        sucio[r]     = true;
        ultimoUso[r] = ++reloj;
        mapa.direccionDe(nombre, categoriaDe(nombre));   // reserva su casa
        return r;
    }

    /**
     * Declara que el registro r pasa a contener 'nombre', sin cargar.
     *
     * Lo primero que hace es QUITARLE ese nombre a cualquier otro
     * registro. Es imprescindible: si R1 tenia el valor viejo de 'n' y
     * ahora el nuevo esta en R3, una lectura posterior de 'n' en el
     * mismo bloque encontraria R1 y operaria con el valor anterior.
     * Esa copia caduca en el momento en que otro registro toma el
     * nombre, y por eso se descarta sin guardarla: lo que contiene
     * acaba de quedar sobrescrito.
     */
    public void anotar(int r, String nombre) {
        if (r < PRIMERO || r > ULTIMO) { return; }
        for (int otro = PRIMERO; otro <= ULTIMO; otro++) {
            if (otro != r && nombre.equals(nombreEn[otro])) {
                nombreEn[otro] = null;
                sucio[otro]    = false;
            }
        }
        nombreEn[r]  = nombre;
        sucio[r]     = true;
        ultimoUso[r] = ++reloj;
        mapa.direccionDe(nombre, categoriaDe(nombre));
    }

    /* ==============================================================
       VOLCADO
       ============================================================== */

    /** Escribe en memoria un registro sucio y lo deja limpio. */
    public void volcar(int r) {
        if (nombreEn[r] != null && sucio[r]) {
            int dir = mapa.direccionDe(nombreEn[r], categoriaDe(nombreEn[r]));
            emitir(new InstruccionMaquina(InstruccionMaquina.STORE, r, dir,
                   InstruccionMaquina.DIRECCION, "guarda " + nombreEn[r]));
            sucio[r] = false;
        }
    }

    /**
     * Frontera de bloque basico: todo lo sucio se escribe y el banco
     * olvida que tenia copias.
     */
    public void volcarTodo() {
        for (int r = PRIMERO; r <= ULTIMO; r++) { volcar(r); }
        for (int r = PRIMERO; r <= ULTIMO; r++) {
            nombreEn[r] = null;
            sucio[r]    = false;
        }
    }

    /** Olvida las copias sin escribirlas. Solo tras un volcado. */
    public void invalidarTodo() {
        for (int r = PRIMERO; r <= ULTIMO; r++) {
            nombreEn[r] = null;
            sucio[r]    = false;
        }
    }

    /** Que nombre tiene copiado el registro r, o null. */
    public String nombreEn(int r) {
        return (r >= PRIMERO && r <= ULTIMO) ? nombreEn[r] : null;
    }

    /**
     * Olvida el contenido de un registro SIN escribirlo en memoria.
     * Solo es licito con un temporal que ya no vuelve a leerse: su
     * valor no le hace falta a nadie, de modo que guardarlo seria una
     * instruccion desperdiciada.
     */
    public void descartar(int r) {
        if (r < PRIMERO || r > ULTIMO) { return; }
        if (nombreEn[r] != null && sucio[r]) { guardadosEvitados++; }
        nombreEn[r] = null;
        sucio[r]    = false;
    }

    /** Un nombre cambio en memoria por otra via: su copia ya no vale. */
    public void invalidar(String nombre) {
        for (int r = PRIMERO; r <= ULTIMO; r++) {
            if (nombre.equals(nombreEn[r])) {
                nombreEn[r] = null;
                sucio[r]    = false;
            }
        }
    }

    /* ==============================================================
       INTERIOR
       ============================================================== */

    private int registroQueTiene(String nombre) {
        if (nombre == null) { return -1; }
        for (int r = PRIMERO; r <= ULTIMO; r++) {
            if (nombre.equals(nombreEn[r])) { return r; }
        }
        return -1;
    }

    /** Un registro libre, o el menos usado recientemente. */
    private int conseguirRegistro() {
        for (int r = PRIMERO; r <= ULTIMO; r++) {
            if (!fijado[r] && nombreEn[r] == null && !sucio[r]) { return r; }
        }
        int victima = -1;
        for (int r = PRIMERO; r <= ULTIMO; r++) {
            if (fijado[r]) { continue; }
            if (victima < 0 || ultimoUso[r] < ultimoUso[victima]) { victima = r; }
        }
        if (victima < 0) { victima = PRIMERO; }   // no deberia ocurrir
        volcar(victima);
        desalojos++;
        nombreEn[victima] = null;
        return victima;
    }

    private void emitir(InstruccionMaquina i) { salida.add(i); }

    /** Clasificacion para la columna "Clase" de la tabla de direcciones. */
    private static String categoriaDe(String nombre) {
        if (nombre == null)            { return "Desconocido"; }
        if (nombre.startsWith("t")
            && nombre.length() > 1
            && Character.isDigit(nombre.charAt(1))) { return "Temporal"; }
        return "Variable";
    }
}
