package act1_analisis_lexico;

/**
 * Clasificacion de los operandos del codigo intermedio.
 *
 * Un operando de tres direcciones es siempre una cadena de texto, pero
 * en el codigo maquina cada clase se traduce distinto:
 *
 *     10            literal   -> LOADI R1, #10      (sin tocar memoria)
 *     verdadero     literal   -> LOADI R1, #1
 *     'a'           literal   -> LOADI R1, #97
 *     "hola"        cadena    -> LOADI R1, #0x4000  (direccion del texto)
 *     total         nombre    -> LOAD  R1, 0x2010   (lee de memoria)
 *
 * Distinguirlos ahorra instrucciones: un literal nunca necesita una
 * direccion de datos ni un acceso a memoria.
 *
 * LIMITACION DECLARADA: la MV-Es opera con enteros de 32 bits. Un
 * literal real se trunca a su parte entera. Soportar reales exigiria
 * registros y operaciones de punto flotante aparte, que quedan fuera
 * del alcance de la practica.
 */
public final class Literales {

    private Literales() { }

    public static boolean esCadena(String s) {
        return s != null && s.length() >= 2
            && s.charAt(0) == '"' && s.charAt(s.length() - 1) == '"';
    }

    public static String sinComillas(String s) {
        return esCadena(s) ? s.substring(1, s.length() - 1) : s;
    }

    public static boolean esCaracter(String s) {
        return s != null && s.length() >= 3
            && s.charAt(0) == '\'' && s.charAt(s.length() - 1) == '\'';
    }

    /**
     * El valor entero de un literal, o null si el operando no lo es
     * (es decir, si es el nombre de una variable o de un temporal).
     */
    public static Integer valorEntero(String s) {
        if (s == null || s.isEmpty()) { return null; }

        if ("verdadero".equals(s)) { return new Integer(1); }
        if ("falso".equals(s))     { return new Integer(0); }

        if (esCaracter(s)) {
            String dentro = s.substring(1, s.length() - 1);
            if (dentro.length() == 1)  { return new Integer(dentro.charAt(0)); }
            if ("\\n".equals(dentro))  { return new Integer('\n'); }
            if ("\\t".equals(dentro))  { return new Integer('\t'); }
            if ("\\0".equals(dentro))  { return new Integer(0); }
            return new Integer(dentro.isEmpty() ? 0 : dentro.charAt(0));
        }

        char primero = s.charAt(0);
        if (!Character.isDigit(primero) && primero != '-' && primero != '+') {
            return null;
        }
        try {
            return new Integer(Integer.parseInt(s));
        } catch (NumberFormatException e) {
            /* Un real: se trunca a su parte entera. */
            try {
                return new Integer((int) Double.parseDouble(s));
            } catch (NumberFormatException e2) {
                return null;
            }
        }
    }

    /** true si el operando es un nombre que vive en memoria. */
    public static boolean esNombre(String s) {
        return s != null && !s.isEmpty()
            && !esCadena(s) && valorEntero(s) == null;
    }

    /** true si el nombre es un temporal generado por el compilador. */
    public static boolean esTemporal(String s) {
        return s != null && s.length() > 1 && s.charAt(0) == 't'
            && Character.isDigit(s.charAt(1));
    }
}
