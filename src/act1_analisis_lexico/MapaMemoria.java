package act1_analisis_lexico;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * ASIGNACION DE DIRECCIONES DE MEMORIA
 *
 * Mientras el codigo es intermedio, los operandos son NOMBRES: 'total',
 * 't3', 'L5'. El procesador no conoce nombres: solo direcciones. Esta
 * clase hace esa traduccion y guarda el resultado en una tabla, que es
 * el segundo entregable de la practica.
 *
 * MAPA DE LA MEMORIA DE LA MV-Es
 *
 *     0x0000 - 0x0FFF   reservado
 *     0x1000 - 0x1FFF   SEGMENTO DE CODIGO    4 bytes por instruccion
 *     0x2000 - 0x3FFF   SEGMENTO DE DATOS     4 bytes por variable
 *     0x4000 - 0x7FFF   CADENAS (solo lectura)
 *     0x8000 - 0xFFFF   PILA
 *
 * Separar codigo y datos no es un capricho: permite que el cargador
 * marque el segmento de codigo como solo lectura y que la pila crezca
 * sin invadir las variables. Es el mismo reparto que hace un sistema
 * operativo real al cargar un ejecutable.
 *
 * POR QUE LA ASIGNACION ES ESTATICA
 *
 * Cada variable recibe una direccion fija, decidida en tiempo de
 * compilacion. Es lo mas simple y basta para C++Es, pero tiene una
 * consecuencia que conviene declarar: si un metodo se llamara a si
 * mismo, las dos activaciones compartirian las mismas direcciones y la
 * segunda pisaria los datos de la primera. Soportar recursion exigiria
 * registros de activacion en la pila, no direcciones fijas.
 */
public class MapaMemoria {

    public static final int INICIO_CODIGO  = 0x1000;
    public static final int INICIO_DATOS   = 0x2000;
    public static final int INICIO_CADENAS = 0x4000;
    public static final int INICIO_PILA    = 0x8000;

    /** Cada palabra de la maquina ocupa 4 bytes. */
    public static final int PALABRA = 4;

    /* Las tres tablas conservan el orden de asignacion: un LinkedHashMap
       recorre en el orden en que se insertaron las claves, que es el
       orden en que el compilador encontro cada nombre. */
    private final Map datos    = new LinkedHashMap();   // nombre  -> direccion
    private final Map cadenas  = new LinkedHashMap();   // literal -> direccion
    private final Map codigo   = new LinkedHashMap();   // etiqueta-> direccion

    /** Para la columna "Clase" de la tabla de direcciones. */
    private final Map categorias = new LinkedHashMap();

    /** Valor inicial de cada dato, para el segmento de datos del ejecutable. */
    private final Map valores = new LinkedHashMap();

    private int proximoDato   = INICIO_DATOS;
    private int proximaCadena = INICIO_CADENAS;

    /* ==============================================================
       DATOS
       ============================================================== */

    /**
     * Devuelve la direccion de un nombre, asignandosela la primera vez
     * que aparece. 'categoria' solo sirve para el reporte.
     */
    public int direccionDe(String nombre, String categoria) {
        Integer d = (Integer) datos.get(nombre);
        if (d != null) { return d.intValue(); }

        if (proximoDato >= INICIO_CADENAS) {
            throw new IllegalStateException(
                "el segmento de datos se agoto: demasiadas variables");
        }
        d = new Integer(proximoDato);
        datos.put(nombre, d);
        categorias.put(nombre, categoria);
        valores.put(nombre, new Integer(0));
        proximoDato += PALABRA;
        return d.intValue();
    }

    public boolean tieneDato(String nombre) { return datos.containsKey(nombre); }

    public void fijarValorInicial(String nombre, int valor) {
        if (datos.containsKey(nombre)) { valores.put(nombre, new Integer(valor)); }
    }

    /* ==============================================================
       CADENAS

       Van en su propia zona porque son de longitud variable y de solo
       lectura. En el ejecutable viajan en una tabla aparte; en memoria
       lo que se guarda en la direccion es el indice de esa tabla.
       ============================================================== */

    public int direccionDeCadena(String literal) {
        Integer d = (Integer) cadenas.get(literal);
        if (d != null) { return d.intValue(); }
        d = new Integer(proximaCadena);
        cadenas.put(literal, d);
        proximaCadena += PALABRA;
        return d.intValue();
    }

    public ArrayList listaDeCadenas() {
        ArrayList l = new ArrayList();
        for (Iterator it = cadenas.keySet().iterator(); it.hasNext(); ) {
            l.add(it.next());
        }
        return l;
    }

    /* ==============================================================
       CODIGO

       Las etiquetas del codigo intermedio y los nombres de los metodos
       se convierten en direcciones del segmento de codigo. No se pueden
       conocer hasta que se sabe cuantas instrucciones las preceden, asi
       que se fijan en una segunda pasada.
       ============================================================== */

    public void fijarDireccionDeCodigo(String etiqueta, int direccion) {
        codigo.put(etiqueta, new Integer(direccion));
    }

    public int direccionDeCodigo(String etiqueta) {
        Integer d = (Integer) codigo.get(etiqueta);
        return (d == null) ? -1 : d.intValue();
    }

    public boolean tieneCodigo(String etiqueta) { return codigo.containsKey(etiqueta); }

    /* ==============================================================
       CONSULTAS
       ============================================================== */

    public int totalDeDatos()   { return datos.size();   }
    public int totalDeCadenas() { return cadenas.size(); }

    public int tamanoDeDatos() { return proximoDato - INICIO_DATOS; }

    /** Los valores iniciales, en el orden de las direcciones. */
    public int[] valoresIniciales() {
        int[] v = new int[datos.size()];
        int i = 0;
        for (Iterator it = valores.values().iterator(); it.hasNext(); ) {
            v[i++] = ((Integer) it.next()).intValue();
        }
        return v;
    }

    /* ==============================================================
       TABLA DE DIRECCIONES  (entregable 2 de la practica)
       ============================================================== */

    private static final String REGLA =
        "======================================================================";

    public void imprimirTabla() {
        System.out.println();
        System.out.println(REGLA);
        System.out.println(" TABLA DE SIMBOLOS CON DIRECCIONES DE MEMORIA");
        System.out.println(REGLA);
        System.out.println(String.format("%-22s %-12s %-12s %s",
            "SIMBOLO", "DIRECCION", "SEGMENTO", "CLASE"));
        System.out.println(
            "----------------------------------------------------------------------");

        for (Iterator it = datos.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry e = (Map.Entry) it.next();
            System.out.println(String.format("%-22s 0x%04X       %-12s %s",
                e.getKey(), (Integer) e.getValue(), "DATOS",
                categorias.get(e.getKey())));
        }
        for (Iterator it = cadenas.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry e = (Map.Entry) it.next();
            String texto = (String) e.getKey();
            if (texto.length() > 20) { texto = texto.substring(0, 17) + "..."; }
            System.out.println(String.format("%-22s 0x%04X       %-12s %s",
                texto, (Integer) e.getValue(), "CADENAS", "Literal"));
        }
        /* Los simbolos de codigo se ordenan por direccion: asi el listado
           sigue el orden en que estan en el segmento. */
        ArrayList porDireccion = new ArrayList(codigo.entrySet());
        java.util.Collections.sort(porDireccion, new java.util.Comparator() {
            public int compare(Object a, Object b) {
                return ((Integer) ((Map.Entry) a).getValue()).intValue()
                     - ((Integer) ((Map.Entry) b).getValue()).intValue();
            }
        });
        for (Iterator it = porDireccion.iterator(); it.hasNext(); ) {
            Map.Entry e = (Map.Entry) it.next();
            String nombre = (String) e.getKey();
            boolean esMetodo = !nombre.startsWith("L")
                            || !esNumero(nombre.substring(1));
            System.out.println(String.format("%-22s 0x%04X       %-12s %s",
                nombre, (Integer) e.getValue(), "CODIGO",
                esMetodo ? "Metodo" : "Etiqueta"));
        }

        System.out.println(REGLA);
        System.out.println(" Datos: " + datos.size() + " (" + tamanoDeDatos()
                         + " bytes)   |   Cadenas: " + cadenas.size()
                         + "   |   Simbolos de codigo: " + codigo.size());
        System.out.println(REGLA);
    }

    private static boolean esNumero(String s) {
        if (s.isEmpty()) { return false; }
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) { return false; }
        }
        return true;
    }
}
