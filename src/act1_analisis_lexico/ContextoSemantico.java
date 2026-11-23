package act1_analisis_lexico;

/**
 * CONTEXTO SEMANTICO
 *
 * Responde a las preguntas que una accion semantica no puede contestar
 * mirando solo su propia produccion:
 *
 *   ¿Estoy dentro de un metodo?      -> para validar 'retornar'
 *   ¿De cual, y que tipo devuelve?   -> para validar el tipo retornado
 *   ¿Estoy dentro de un ciclo?       -> para validar 'romper' y 'continuar'
 *   ¿Dentro de un 'segun'?           -> 'romper' tambien es valido ahi
 *
 * EL PROBLEMA QUE RESUELVE
 *
 * El analizador es ascendente: el cuerpo de un ciclo se reduce ANTES que
 * el ciclo que lo contiene. Cuando la sentencia 'romper' se reduce, la
 * regla 'ciclo_mientras' todavia no existe, de modo que contar
 * reducciones no sirve para saber si estamos dentro de un ciclo.
 *
 * La solucion es la misma que se uso con la clase y con el metodo:
 * separar el ENCABEZADO del ciclo en su propia regla. Al reducirse el
 * encabezado se incrementa la profundidad, y al reducirse el ciclo
 * completo se decrementa. Entre esos dos momentos se analiza el cuerpo,
 * que es justo cuando 'romper' necesita preguntar.
 */
public class ContextoSemantico {

    private final ManejadorTipos manejador;

    /* Metodo que se esta analizando, o null fuera de todo metodo. */
    private Simbolo metodoActual = null;

    /* true si el metodo en curso ya ejecuto un 'retornar' con valor. */
    private boolean retornoConValor = false;

    /* Cuantos ciclos y cuantos 'segun' envuelven al punto actual. */
    private int profundidadDeCiclo  = 0;
    private int profundidadDeSegun  = 0;

    public ContextoSemantico(ManejadorTipos manejador) {
        this.manejador = manejador;
    }

    /* ==============================================================
       METODO EN CURSO
       ============================================================== */

    public void entrarMetodo(Simbolo metodo) {
        metodoActual    = metodo;
        retornoConValor = false;
        /* Un metodo no hereda los ciclos de quien lo rodea. */
        profundidadDeCiclo = 0;
        profundidadDeSegun = 0;
    }

    /**
     * Cierra el metodo y comprueba la regla de retorno obligatorio.
     *
     * LIMITACION ASUMIDA: se comprueba que exista AL MENOS UN 'retornar'
     * con valor, no que todos los caminos de ejecucion devuelvan uno.
     * Lo segundo exige un analisis del grafo de flujo de control, que no
     * puede resolverse con una accion local en una sola produccion. El
     * propio enunciado lo senala.
     */
    public void salirMetodo(int linea, int columna) {
        if (metodoActual != null
            && !ManejadorTipos.VACIO.equals(metodoActual.getTipoDato())
            && !retornoConValor) {

            manejador.reportar(
                "el metodo '" + metodoActual.getId() + "' debe devolver un"
                + " valor compatible con el tipo '" + metodoActual.getTipoDato()
                + "' y ningun camino de ejecucion lo hace",
                linea, columna);
        }
        metodoActual    = null;
        retornoConValor = false;
        profundidadDeCiclo = 0;
        profundidadDeSegun = 0;
    }

    public Simbolo getMetodoActual()  { return metodoActual;         }
    public boolean dentroDeUnMetodo() { return metodoActual != null; }

    public void marcarRetornoConValor() { retornoConValor = true; }

    /* ==============================================================
       CICLOS Y SELECCION MULTIPLE
       ============================================================== */

    public void entrarCiclo() { profundidadDeCiclo++; }
    public void salirCiclo()  { if (profundidadDeCiclo > 0) { profundidadDeCiclo--; } }

    public void entrarSegun() { profundidadDeSegun++; }
    public void salirSegun()  { if (profundidadDeSegun > 0) { profundidadDeSegun--; } }

    public boolean dentroDeUnCiclo() { return profundidadDeCiclo > 0; }
    public boolean dentroDeUnSegun() { return profundidadDeSegun > 0; }

    /* ==============================================================
       VALIDACION DE LAS TRANSFERENCIAS DE CONTROL
       ============================================================== */

    /**
     * 'romper' es valido dentro de un ciclo y tambien dentro de un
     * 'segun', donde sirve para terminar un caso. Es la regla de C++.
     */
    public void validarRomper(int linea, int columna) {
        if (!dentroDeUnCiclo() && !dentroDeUnSegun()) {
            manejador.reportar(
                "la instruccion 'romper' no se encuentra dentro de una"
                + " estructura que permita su utilizacion; solo es valida"
                + " dentro de un ciclo o de un 'segun'",
                linea, columna);
        }
    }

    /**
     * 'continuar' solo es valido dentro de un ciclo. A diferencia de
     * 'romper', dentro de un 'segun' no tiene sentido: no hay nada que
     * continuar.
     */
    public void validarContinuar(int linea, int columna) {
        if (!dentroDeUnCiclo()) {
            manejador.reportar(
                "la instruccion 'continuar' debe utilizarse dentro de una"
                + " estructura de iteracion",
                linea, columna);
        }
    }

    /* ==============================================================
       VALIDACION DE 'retornar'
       ============================================================== */

    /** retornar <expresion> ; */
    public void validarRetornoConValor(Expresion valor, int linea, int columna) {

        if (!dentroDeUnMetodo()) {
            manejador.reportar(
                "la instruccion 'retornar' no puede utilizarse fuera de un"
                + " metodo o funcion", linea, columna);
            return;
        }

        String declarado = metodoActual.getTipoDato();

        if (ManejadorTipos.VACIO.equals(declarado)) {
            manejador.reportar(
                "el metodo '" + metodoActual.getId() + "' esta declarado como"
                + " 'vacio' y no puede devolver un valor",
                linea, columna);
            return;
        }

        if (!manejador.esAsignable(declarado, valor.getTipo())) {
            manejador.reportar(
                "el metodo '" + metodoActual.getId() + "' declara un retorno de"
                + " tipo '" + declarado + "', pero la expresion retornada es de"
                + " tipo '" + valor.getTipo() + "'",
                linea, columna);
            return;
        }

        retornoConValor = true;
    }

    /** retornar ; */
    public void validarRetornoSinValor(int linea, int columna) {

        if (!dentroDeUnMetodo()) {
            manejador.reportar(
                "la instruccion 'retornar' no puede utilizarse fuera de un"
                + " metodo o funcion", linea, columna);
            return;
        }

        String declarado = metodoActual.getTipoDato();

        if (!ManejadorTipos.VACIO.equals(declarado)) {
            manejador.reportar(
                "el metodo '" + metodoActual.getId() + "' declara un retorno de"
                + " tipo '" + declarado + "', de modo que 'retornar' debe ir"
                + " acompanado de una expresion",
                linea, columna);
        }
    }
}
