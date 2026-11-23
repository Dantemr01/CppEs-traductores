package act1_analisis_lexico;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/**
 * ENTORNO DE EJECUCION DE LA MV-Es
 *
 * Carga un archivo .mve y lo ejecuta. Es la ultima pieza de la
 * practica: sin ella el codigo maquina seria una lista de bytes que
 * nadie comprueba, y con ella se puede demostrar que la traduccion es
 * correcta, porque el programa produce la salida que se espera.
 *
 * LO QUE HACE EL CARGADOR, EN ORDEN
 *
 *   1. Comprueba el numero magico del archivo.
 *   2. Reserva la memoria y copia cada segmento en su direccion.
 *   3. Inicializa los registros y los punteros de pila.
 *   4. Pone el contador de programa en la direccion de entrada.
 *   5. Ejecuta hasta encontrar HALT.
 *
 * DOS PILAS, NO UNA
 *
 * La MV-Es separa la pila de CONTROL (direcciones de retorno de CALL)
 * de la pila de DATOS (argumentos de PUSH y POP). En un procesador real
 * ambas comparten memoria y el prologo de cada funcion tiene que
 * saltarse la direccion de retorno para llegar a sus argumentos.
 * Separarlas evita esa aritmetica y deja el convenio de llamada en dos
 * reglas: quien llama apila sus argumentos, quien es llamado los
 * desapila.
 */
public class MaquinaVirtual {

    private static final int LIMITE_INSTRUCCIONES = 2000000;

    private final ArchivoEjecutable.Imagen imagen;

    private final int[] registros = new int[BancoRegistros.TOTAL + 1];
    private final int[] pilaDatos = new int[4096];
    private final int[] pilaLlamadas = new int[1024];

    private int cimaDatos = 0;
    private int cimaLlamadas = 0;
    private int contador = 0;         // PC, como direccion
    private int ejecutadas = 0;

    /** true mientras se estan encadenando instrucciones de impresion. */
    private boolean imprimiendo = false;

    private final BufferedReader teclado =
        new BufferedReader(new InputStreamReader(System.in));

    public MaquinaVirtual(ArchivoEjecutable.Imagen imagen) {
        this.imagen = imagen;
    }

    public int getEjecutadas() { return ejecutadas; }

    private static final String REGLA =
        "======================================================================";

    /* ==============================================================
       EJECUCION
       ============================================================== */

    public void ejecutar() {
        System.out.println();
        System.out.println(REGLA);
        System.out.println(" EJECUCION DEL PROGRAMA");
        System.out.println(REGLA);
        System.out.println(" Cargando: " + imagen.codigo.length
                         + " instrucciones, " + imagen.datos.length
                         + " palabras de datos, "
                         + imagen.cadenas.length + " cadenas");
        System.out.println(" Entrada en "
                         + String.format("0x%04X", new Integer(imagen.entrada)));
        System.out.println(
            "----------------------------------------------------------------------");

        contador = imagen.entrada;
        boolean corriendo = true;

        try {
            while (corriendo) {
                if (++ejecutadas > LIMITE_INSTRUCCIONES) {
                    cerrarLinea();
                    System.out.println("[la ejecucion se detuvo: se supero el"
                                     + " limite de instrucciones]");
                    break;
                }
                int indice = (contador - MapaMemoria.INICIO_CODIGO)
                           / MapaMemoria.PALABRA;
                if (indice < 0 || indice >= imagen.codigo.length) {
                    cerrarLinea();
                    System.out.println("[el contador de programa salio del"
                        + " segmento de codigo: "
                        + String.format("0x%04X", new Integer(contador)) + "]");
                    break;
                }

                int palabra  = imagen.codigo[indice];
                int op       = (palabra >>> 24) & 0xFF;
                int reg      = (palabra >>> 16) & 0xFF;
                int operando = palabra & 0xFFFF;

                contador += MapaMemoria.PALABRA;      // por omision, la siguiente
                corriendo = ejecutarUna(op, reg, operando);
            }
        } catch (RuntimeException e) {
            cerrarLinea();
            System.out.println("[error en tiempo de ejecucion: "
                             + e.getMessage() + "]");
        }

        cerrarLinea();
        System.out.println(
            "----------------------------------------------------------------------");
        System.out.println(" Instrucciones ejecutadas: " + ejecutadas);
        System.out.println(REGLA);
    }

    private boolean ejecutarUna(int op, int reg, int operando) {
        switch (op) {
            case InstruccionMaquina.LOAD:
                registros[reg] = leerMemoria(operando);                  break;
            case InstruccionMaquina.LOADI:
                registros[reg] = operando;                               break;
            case InstruccionMaquina.STORE:
                escribirMemoria(operando, registros[reg]);               break;
            case InstruccionMaquina.MOVE:
                registros[reg] = registros[operando];                    break;

            case InstruccionMaquina.ADD:
                registros[reg] += registros[operando];                   break;
            case InstruccionMaquina.SUB:
                registros[reg] -= registros[operando];                   break;
            case InstruccionMaquina.MUL:
                registros[reg] *= registros[operando];                   break;
            case InstruccionMaquina.DIV:
                if (registros[operando] == 0) {
                    throw new RuntimeException("division entre cero");
                }
                registros[reg] /= registros[operando];                   break;
            case InstruccionMaquina.MOD:
                if (registros[operando] == 0) {
                    throw new RuntimeException("modulo entre cero");
                }
                registros[reg] %= registros[operando];                   break;
            case InstruccionMaquina.NEG:
                registros[reg] = -registros[reg];                        break;

            case InstruccionMaquina.CMPLT:
                registros[reg] = bool(registros[reg] <  registros[operando]); break;
            case InstruccionMaquina.CMPLE:
                registros[reg] = bool(registros[reg] <= registros[operando]); break;
            case InstruccionMaquina.CMPGT:
                registros[reg] = bool(registros[reg] >  registros[operando]); break;
            case InstruccionMaquina.CMPGE:
                registros[reg] = bool(registros[reg] >= registros[operando]); break;
            case InstruccionMaquina.CMPEQ:
                registros[reg] = bool(registros[reg] == registros[operando]); break;
            case InstruccionMaquina.CMPNE:
                registros[reg] = bool(registros[reg] != registros[operando]); break;

            case InstruccionMaquina.AND:
                registros[reg] = bool(registros[reg] != 0
                                   && registros[operando] != 0);         break;
            case InstruccionMaquina.OR:
                registros[reg] = bool(registros[reg] != 0
                                   || registros[operando] != 0);         break;
            case InstruccionMaquina.NOT:
                registros[reg] = bool(registros[reg] == 0);              break;

            case InstruccionMaquina.JMP:
                contador = operando;                                     break;
            case InstruccionMaquina.JZ:
                if (registros[reg] == 0) { contador = operando; }        break;
            case InstruccionMaquina.JNZ:
                if (registros[reg] != 0) { contador = operando; }        break;

            case InstruccionMaquina.CALL:
                if (cimaLlamadas >= pilaLlamadas.length) {
                    throw new RuntimeException("desbordamiento de la pila de"
                        + " llamadas (puede ser una recursion, que la"
                        + " asignacion estatica no soporta)");
                }
                pilaLlamadas[cimaLlamadas++] = contador;
                contador = operando;                                     break;
            case InstruccionMaquina.RET:
                if (cimaLlamadas == 0) { return false; }   // retorno del ultimo
                contador = pilaLlamadas[--cimaLlamadas];                 break;

            case InstruccionMaquina.PUSH:
                if (cimaDatos >= pilaDatos.length) {
                    throw new RuntimeException("desbordamiento de la pila de datos");
                }
                pilaDatos[cimaDatos++] = registros[reg];                 break;
            case InstruccionMaquina.POP:
                if (cimaDatos == 0) {
                    throw new RuntimeException("la pila de datos esta vacia");
                }
                registros[reg] = pilaDatos[--cimaDatos];                 break;

            case InstruccionMaquina.READ:
                registros[reg] = leerDelTeclado();                       break;
            case InstruccionMaquina.PRINT:
                System.out.print(registros[reg]);
                imprimiendo = true;                                      break;
            case InstruccionMaquina.PRINTS:
                System.out.print(cadenaEn(operando));
                imprimiendo = true;                                      break;
            case InstruccionMaquina.NL:
                cerrarLinea();                                           break;

            case InstruccionMaquina.HALT:
                cerrarLinea();
                return false;

            default:
                throw new RuntimeException("codigo de operacion desconocido: "
                    + String.format("0x%02X", new Integer(op)));
        }
        return true;
    }

    /* ==============================================================
       MEMORIA
       ============================================================== */

    private int leerMemoria(int direccion) {
        int i = (direccion - MapaMemoria.INICIO_DATOS) / MapaMemoria.PALABRA;
        if (i < 0 || i >= imagen.datos.length) {
            throw new RuntimeException("lectura fuera del segmento de datos: "
                + String.format("0x%04X", new Integer(direccion)));
        }
        return imagen.datos[i];
    }

    private void escribirMemoria(int direccion, int valor) {
        int i = (direccion - MapaMemoria.INICIO_DATOS) / MapaMemoria.PALABRA;
        if (i < 0 || i >= imagen.datos.length) {
            throw new RuntimeException("escritura fuera del segmento de datos: "
                + String.format("0x%04X", new Integer(direccion)));
        }
        imagen.datos[i] = valor;
    }

    private String cadenaEn(int direccion) {
        int i = (direccion - MapaMemoria.INICIO_CADENAS) / MapaMemoria.PALABRA;
        if (i < 0 || i >= imagen.cadenas.length) { return "?"; }
        return imagen.cadenas[i];
    }

    /* ==============================================================
       ENTRADA Y SALIDA
       ============================================================== */

    /** Cierra la linea de salida si habia algo escrito en ella. */
    private void cerrarLinea() {
        if (imprimiendo) { System.out.println(); imprimiendo = false; }
    }

    private int leerDelTeclado() {
        try {
            String linea = teclado.readLine();
            if (linea == null) { return 0; }
            linea = linea.trim();
            if (linea.isEmpty()) { return 0; }
            return Integer.parseInt(linea);
        } catch (IOException e) {
            return 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int bool(boolean b) { return b ? 1 : 0; }
}
