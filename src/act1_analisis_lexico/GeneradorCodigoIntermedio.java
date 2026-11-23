package act1_analisis_lexico;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/**
 * GENERADOR DE CODIGO INTERMEDIO DE TRES DIRECCIONES
 *
 * Recibe las llamadas de las acciones semanticas de la gramatica y va
 * acumulando una lista de instrucciones. Es la fase que faltaba entre el
 * analisis semantico y la optimizacion.
 *
 * DOS SERVICIOS QUE DA A LA GRAMATICA
 *
 *   nuevoTemporal()   t1, t2, t3... para guardar resultados intermedios
 *   nuevaEtiqueta()   L1, L2, L3... para el control de flujo
 *
 * LA PILA DE ETIQUETAS
 *
 * Una estructura de control necesita emitir un salto ANTES de su cuerpo y
 * la etiqueta de destino DESPUES. Como el analizador es ascendente, esas
 * dos emisiones ocurren en reducciones distintas, y la segunda no puede
 * ver el valor que produjo la primera.
 *
 * Por eso la etiqueta pendiente se guarda en una PILA: el encabezado la
 * apila al emitir el salto y el cierre la desapila al emitir el destino.
 * Siendo una pila, el anidamiento de estructuras funciona solo.
 */
public class GeneradorCodigoIntermedio {

    private final ArrayList instrucciones = new ArrayList();

    private int contadorTemporal = 0;
    private int contadorEtiqueta = 0;

    /** Etiquetas pendientes de cerrar, por estructura de control abierta. */
    private final ArrayList pilaDeEtiquetas = new ArrayList();

    /** Destino de 'romper': la etiqueta de salida de la estructura actual. */
    private final ArrayList pilaDeRupturas = new ArrayList();

    /** Destino de 'continuar': donde reanuda la iteracion el ciclo actual. */
    private final ArrayList pilaDeContinuaciones = new ArrayList();

    /** Lugar donde quedo el valor evaluado por cada 'segun' abierto. */
    private final ArrayList pilaDeSegun = new ArrayList();

    /** Tramos de codigo extraidos que se volveran a poner mas adelante. */
    private final ArrayList pilaDeTramos = new ArrayList();

    /** Nombres que el optimizador no debe eliminar: globales y atributos. */
    private final Set observables = new HashSet();

    /** Linea del fuente que se esta traduciendo, para el reporte. */
    private int lineaActual = 0;

    public void setLineaActual(int l) { lineaActual = l; }

    public ArrayList getInstrucciones() { return instrucciones; }

    public boolean estaVacio() { return instrucciones.isEmpty(); }

    /* ==============================================================
       NOMBRES NUEVOS
       ============================================================== */

    public String nuevoTemporal() { return "t" + (++contadorTemporal); }

    public String nuevaEtiqueta() { return "L" + (++contadorEtiqueta); }

    public int totalDeTemporales() { return contadorTemporal; }

    /* ==============================================================
       NOMBRES OBSERVABLES

       Un atributo o una variable global puede leerse desde otro metodo,
       de modo que asignarle un valor NUNCA es codigo muerto aunque en
       este metodo no vuelva a leerse. Los temporales y las variables
       locales si pueden eliminarse.
       ============================================================== */

    public void marcarObservable(String nombre) {
        if (nombre != null) { observables.add(nombre); }
    }

    public Set getObservables() { return observables; }

    /* ==============================================================
       EMISION
       ============================================================== */

    private String emitir(String op, String a1, String a2, String res) {
        instrucciones.add(new Instruccion(op, a1, a2, res, lineaActual));
        return res;
    }

    /** t = a op b. Devuelve el temporal donde quedo el resultado. */
    public String emitirBinaria(String operador, String a, String b) {
        return emitir(operador, a, b, nuevoTemporal());
    }

    /** t = op a. Para el menos unario y la negacion logica. */
    public String emitirUnaria(String operador, String a) {
        return emitir(operador, a, null, nuevoTemporal());
    }

    /** x = y */
    public void emitirAsignacion(String destino, String origen) {
        emitir(Instruccion.ASIGNA, origen, null, destino);
    }

    public void emitirEtiqueta(String etiqueta) {
        emitir(Instruccion.ETIQUETA, null, null, etiqueta);
    }

    public void emitirGoto(String etiqueta) {
        emitir(Instruccion.GOTO, null, null, etiqueta);
    }

    public void emitirSaltoSiFalso(String condicion, String etiqueta) {
        emitir(Instruccion.IF_FALSE, condicion, null, etiqueta);
    }

    public void emitirSaltoSiCierto(String condicion, String etiqueta) {
        emitir(Instruccion.IF_CIERTO, condicion, null, etiqueta);
    }

    public void emitirParametro(String valor) {
        emitir(Instruccion.PARAM, valor, null, null);
    }

    /** t = call f, n  cuando el metodo devuelve valor; call f, n si no. */
    public String emitirLlamada(String metodo, int argumentos, boolean devuelveValor) {
        String destino = devuelveValor ? nuevoTemporal() : null;
        return emitir(Instruccion.LLAMADA, metodo,
                      String.valueOf(argumentos), destino);
    }

    public void emitirRetorno(String valor) {
        emitir(Instruccion.RETORNO, valor, null, null);
    }

    public void emitirLectura(String destino) {
        emitir(Instruccion.LEER, null, null, destino);
    }

    public void emitirImpresion(String valor) {
        emitir(Instruccion.IMPRIMIR, valor, null, null);
    }

    public void emitirInicioFuncion(String nombre) {
        emitir(Instruccion.FUNCION, null, null, nombre);
    }

    public void emitirFinFuncion(String nombre) {
        emitir(Instruccion.FIN_FUNC, null, null, nombre);
    }

    /* ==============================================================
       PILA DE ETIQUETAS PENDIENTES
       ============================================================== */

    public void apilarEtiqueta(String etiqueta) {
        pilaDeEtiquetas.add(etiqueta);
    }

    /** Devuelve y quita la etiqueta pendiente mas reciente. */
    public String desapilarEtiqueta() {
        if (pilaDeEtiquetas.isEmpty()) { return nuevaEtiqueta(); }
        return (String) pilaDeEtiquetas.remove(pilaDeEtiquetas.size() - 1);
    }

    /** Consulta sin quitar, para el 'sino' y para el 'continuar'. */
    public String cimaDeEtiquetas() {
        if (pilaDeEtiquetas.isEmpty()) { return null; }
        return (String) pilaDeEtiquetas.get(pilaDeEtiquetas.size() - 1);
    }

    public void limpiarPila() {
        pilaDeEtiquetas.clear();
        pilaDeRupturas.clear();
        pilaDeContinuaciones.clear();
        pilaDeSegun.clear();
        pilaDeTramos.clear();
    }

    /* --- Destino de 'romper' --- */

    public void apilarRuptura(String etiqueta) { pilaDeRupturas.add(etiqueta); }

    public String cimaDeRupturas() { return cima(pilaDeRupturas); }

    public void desapilarRuptura() { quitar(pilaDeRupturas); }

    /* --- Destino de 'continuar' --- */

    public void apilarContinuacion(String etiqueta) {
        pilaDeContinuaciones.add(etiqueta);
    }

    public String cimaDeContinuaciones() { return cima(pilaDeContinuaciones); }

    public void desapilarContinuacion() { quitar(pilaDeContinuaciones); }

    /* --- Valor evaluado por el 'segun' --- */

    public void apilarValorSegun(String lugar) { pilaDeSegun.add(lugar); }

    public String cimaDeValoresSegun() { return cima(pilaDeSegun); }

    public void desapilarValorSegun() { quitar(pilaDeSegun); }

    private String cima(ArrayList pila) {
        if (pila.isEmpty()) { return null; }
        return (String) pila.get(pila.size() - 1);
    }

    private void quitar(ArrayList pila) {
        if (!pila.isEmpty()) { pila.remove(pila.size() - 1); }
    }

    /* ==============================================================
       REACOMODO DE INSTRUCCIONES YA EMITIDAS

       El analizador es ascendente, de modo que el codigo se emite en el
       ORDEN EN QUE SE ESCRIBIO, no en el orden en que debe ejecutarse.
       El caso claro es el ciclo 'para': la actualizacion se escribe en el
       encabezado pero se ejecuta despues del cuerpo.

       La solucion es anotar la POSICION de la lista en la que empieza un
       tramo y, cuando ya se sabe donde va, moverlo o insertar una
       etiqueta delante de el. Las posiciones las aportan las marcas
       vacias de la gramatica.
       ============================================================== */

    /** Cuantas instrucciones hay emitidas en este momento. */
    public int posicion() { return instrucciones.size(); }

    /** Coloca una etiqueta DELANTE del tramo que empieza en 'pos'. */
    public void insertarEtiqueta(int pos, String etiqueta) {
        if (pos < 0 || pos > instrucciones.size()) { emitirEtiqueta(etiqueta); return; }
        instrucciones.add(pos,
            new Instruccion(Instruccion.ETIQUETA, null, null, etiqueta, lineaActual));
    }

    /** Saca de la lista el tramo que va de 'pos' al final y lo devuelve. */
    public ArrayList extraerDesde(int pos) {
        ArrayList tramo = new ArrayList();
        if (pos < 0 || pos > instrucciones.size()) { return tramo; }
        while (instrucciones.size() > pos) {
            tramo.add(instrucciones.remove(pos));
        }
        return tramo;
    }

    /** Vuelve a poner al final un tramo extraido antes. */
    public void reinsertar(ArrayList tramo) {
        if (tramo != null) { instrucciones.addAll(tramo); }
    }

    /* Los tramos tambien van en pila: los ciclos 'para' pueden anidarse. */

    public void apilarTramo(ArrayList tramo) { pilaDeTramos.add(tramo); }

    public ArrayList desapilarTramo() {
        if (pilaDeTramos.isEmpty()) { return new ArrayList(); }
        return (ArrayList) pilaDeTramos.remove(pilaDeTramos.size() - 1);
    }

    /* ==============================================================
       IMPRESION
       ============================================================== */

    private static final String REGLA =
        "======================================================================";

    public void imprimir(String titulo) {
        System.out.println();
        System.out.println(REGLA);
        System.out.println(" " + titulo);
        System.out.println(REGLA);

        if (instrucciones.isEmpty()) {
            System.out.println("  (no se genero ninguna instruccion)");
            System.out.println(REGLA);
            return;
        }

        int n = 0;
        for (int i = 0; i < instrucciones.size(); i++) {
            Instruccion ins = (Instruccion) instrucciones.get(i);
            if (ins.estaEliminada()) { continue; }
            n++;
            System.out.println(String.format("%3d  %s", n, ins.comoLinea()));
        }
        System.out.println(REGLA);
        System.out.println(" Instrucciones: " + n
                         + "   |   Temporales usados: " + contadorTemporal
                         + "   |   Etiquetas: " + contadorEtiqueta);
    }

    /** Cuantas instrucciones siguen vivas. */
    public int instruccionesVivas() {
        int n = 0;
        for (int i = 0; i < instrucciones.size(); i++) {
            if (!((Instruccion) instrucciones.get(i)).estaEliminada()) { n++; }
        }
        return n;
    }
}
