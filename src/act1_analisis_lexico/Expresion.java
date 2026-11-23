package act1_analisis_lexico;

/**
 * Resultado de evaluar una expresion durante el analisis.
 *
 * Guarda dos cosas a la vez:
 *
 *   texto -> la reconstruccion de la expresion tal como se escribio, que es
 *            lo que se imprime en los mensajes "Expresion reconocida: ..."
 *   tipo  -> el tipo de dato que la expresion produce, que es lo que usa el
 *            analizador semantico para verificar compatibilidades
 *
 * IMPORTANTE: toString() devuelve el texto. Gracias a eso, todas las acciones
 * de la gramatica que ya concatenaban la expresion en un mensaje
 * ("Asignacion reconocida: " + e) siguen funcionando sin cambios, aunque el
 * no terminal ya no devuelva un String sino un objeto Expresion.
 */
public class Expresion {

    private final String texto;
    private final String tipo;

    /**
     * Donde vive el valor en el codigo intermedio: el nombre de la
     * variable, el literal, o el temporal donde quedo el resultado.
     *
     * Es el tercer dato que necesita la generacion de codigo. El TEXTO
     * sirve para los mensajes, el TIPO para la verificacion semantica, y
     * el LUGAR para componer la instruccion de tres direcciones. Para una
     * hoja los tres coinciden; para  a + b  el texto es "a + b" y el
     * lugar es "t1".
     */
    private final String lugar;

    public Expresion(String texto, String tipo) {
        this(texto, tipo, texto);
    }

    public Expresion(String texto, String tipo, String lugar) {
        this.texto = texto;
        this.tipo  = tipo;
        this.lugar = lugar;
    }

    public String getTexto() { return texto; }
    public String getTipo()  { return tipo;  }
    public String getLugar() { return lugar; }

    /** true si el tipo ya quedo invalidado por un error previo. */
    public boolean esError() {
        return ManejadorTipos.ERROR.equals(tipo);
    }

    @Override
    public String toString() { return texto; }
}
