package act1_analisis_lexico;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * OPTIMIZADOR DE CODIGO INTERMEDIO
 *
 * Elimina del codigo de tres direcciones las instrucciones y variables que
 * no influyen en el resultado final del programa. Aplica las cuatro
 * tecnicas que pide el enunciado, en este orden:
 *
 *   1. Instrucciones inalcanzables   lo que sigue a un salto incondicional
 *   2. Calculos repetidos            la misma operacion con los mismos datos
 *   3. Asignaciones sobrescritas     un valor que se pisa sin haberse leido
 *   4. Variables no utilizadas       se les asigna un valor y nadie lo lee
 *
 * EL ORDEN IMPORTA, y no es arbitrario: cada pasada crea trabajo para la
 * siguiente. Quitar instrucciones inalcanzables deja variables sin lectores;
 * reemplazar un calculo repetido deja su temporal sin uso. Por eso la
 * cuarta pasada va al final y se repite hasta que no encuentra nada mas:
 * eliminar una instruccion puede dejar muerta a la que la alimentaba.
 *
 * QUE NO SE ELIMINA NUNCA
 *
 *   - una llamada a metodo, porque puede imprimir o modificar un atributo
 *   - 'read' e 'print', que son entrada y salida
 *   - una asignacion a un ATRIBUTO o a una variable GLOBAL, porque otro
 *     metodo puede leerla; esos nombres se marcan como observables
 *
 * Nada de esto se borra de la lista: cada instruccion queda MARCADA con el
 * motivo. Asi el reporte puede mostrar el antes, el despues y la razon de
 * cada eliminacion, que es lo que el enunciado pide ver en consola.
 */
public class OptimizadorCodigo {

    private final ArrayList instrucciones;
    private final Set       observables;

    /* Lo eliminado por cada tecnica, para el reporte. */
    private final ArrayList porInalcanzable  = new ArrayList();
    private final ArrayList porRepetido      = new ArrayList();
    private final ArrayList porSobrescrita   = new ArrayList();
    private final ArrayList porNoUtilizada   = new ArrayList();

    private int instruccionesIniciales = 0;

    public OptimizadorCodigo(GeneradorCodigoIntermedio generador) {
        this.instrucciones = generador.getInstrucciones();
        this.observables   = generador.getObservables();
    }

    /* ==============================================================
       PUNTO DE ENTRADA
       ============================================================== */

    public void optimizar() {
        instruccionesIniciales = vivas();

        eliminarInalcanzables();
        eliminarCalculosRepetidos();
        eliminarAsignacionesSobrescritas();
        eliminarVariablesNoUtilizadas();
    }

    /* ==============================================================
       1. INSTRUCCIONES INALCANZABLES

       Despues de un 'goto' o de un 'return' no hay forma de llegar a la
       instruccion siguiente: el flujo ya se fue a otro lado. Esa zona
       muerta termina en la primera ETIQUETA, porque ahi si se puede
       entrar desde un salto de otra parte del programa.
       ============================================================== */
    private void eliminarInalcanzables() {
        boolean inalcanzable = false;

        for (int i = 0; i < instrucciones.size(); i++) {
            Instruccion ins = (Instruccion) instrucciones.get(i);
            if (ins.estaEliminada()) { continue; }

            /* Una etiqueta vuelve a hacer alcanzable el codigo. */
            if (ins.esEtiqueta()
                || Instruccion.FUNCION.equals(ins.getOperador())
                || Instruccion.FIN_FUNC.equals(ins.getOperador())) {
                inalcanzable = false;
                continue;
            }

            if (inalcanzable) {
                ins.eliminar("inalcanzable: el flujo ya se desvio antes");
                porInalcanzable.add(ins);
                continue;
            }

            if (ins.cortaElFlujo()) { inalcanzable = true; }
        }
    }

    /* ==============================================================
       2. CALCULOS REPETIDOS

       Si  t1 = a + b  ya se calculo y ni 'a' ni 'b' cambiaron desde
       entonces, un segundo  t2 = a + b  es trabajo repetido: basta con
       que las instrucciones que leian t2 lean t1.

       El analisis se limita a un BLOQUE BASICO, es decir, a un tramo sin
       etiquetas ni saltos. Cruzar un salto exigiria saber por que caminos
       se puede llegar, y una suposicion equivocada ahi cambiaria el
       resultado del programa.
       ============================================================== */
    private void eliminarCalculosRepetidos() {
        Map disponibles = new HashMap();   /* "a + b" -> temporal */

        for (int i = 0; i < instrucciones.size(); i++) {
            Instruccion ins = (Instruccion) instrucciones.get(i);
            if (ins.estaEliminada()) { continue; }

            /* Frontera de bloque basico: lo calculado deja de ser valido */
            if (ins.esEtiqueta() || ins.esGoto() || ins.esSaltoCondicional()
                || ins.esLlamada() || ins.esRetorno()
                || Instruccion.FUNCION.equals(ins.getOperador())
                || Instruccion.FIN_FUNC.equals(ins.getOperador())) {
                disponibles.clear();
                continue;
            }

            if (ins.esCalculoPuro()) {
                String clave = ins.claveDelCalculo();
                String previo = (String) disponibles.get(clave);

                if (previo != null) {
                    String repetido = ins.getResultado();
                    ins.eliminar("calculo repetido: '" + clave
                                 + "' ya estaba en " + previo);
                    porRepetido.add(ins);
                    sustituirDesde(i + 1, repetido, previo);
                    continue;
                }

                /* El destino se redefine, de modo que lo que valia antes
                   deja de valer. Hay que invalidar ANTES de registrar el
                   calculo nuevo: al reves se borraria la entrada que se
                   acaba de insertar. */
                invalidar(disponibles, ins.getResultado());
                disponibles.put(clave, ins.getResultado());
                continue;
            }

            /* Cualquier otra instruccion que redefina un nombre invalida
               los calculos que lo leian. */
            if (ins.asignaResultado()) {
                invalidar(disponibles, ins.getResultado());
            }
        }
    }

    /** Quita del mapa los calculos que leian el nombre redefinido. */
    private void invalidar(Map disponibles, String nombre) {
        ArrayList aQuitar = new ArrayList();
        for (Object o : disponibles.keySet()) {
            String clave = (String) o;
            String[] partes = clave.split(" ");
            for (int i = 0; i < partes.length; i++) {
                if (partes[i].equals(nombre)) { aQuitar.add(clave); break; }
            }
            if (nombre.equals(disponibles.get(clave))) { aQuitar.add(clave); }
        }
        for (int i = 0; i < aQuitar.size(); i++) {
            disponibles.remove(aQuitar.get(i));
        }
    }

    private void sustituirDesde(int desde, String viejo, String nuevo) {
        for (int j = desde; j < instrucciones.size(); j++) {
            Instruccion otra = (Instruccion) instrucciones.get(j);
            if (otra.estaEliminada()) { continue; }
            otra.sustituirOperando(viejo, nuevo);
        }
    }

    /* ==============================================================
       3. ASIGNACIONES SOBRESCRITAS

       En  temp = a;  temp = b;  la primera asignacion no sirve de nada
       si entre las dos nadie leyo 'temp'. El valor se pisa antes de
       usarse.

       Tambien se limita al bloque basico: con un salto de por medio, la
       primera asignacion podria ser la que vale en otro camino.
       ============================================================== */
    private void eliminarAsignacionesSobrescritas() {
        for (int i = 0; i < instrucciones.size(); i++) {
            Instruccion ins = (Instruccion) instrucciones.get(i);
            if (ins.estaEliminada())          { continue; }
            if (!ins.asignaResultado())       { continue; }
            if (ins.tieneEfectoColateral())   { continue; }

            String destino = ins.getResultado();
            if (observables.contains(destino)) { continue; }

            /* Busca hacia adelante, dentro del mismo bloque basico. */
            for (int j = i + 1; j < instrucciones.size(); j++) {
                Instruccion sig = (Instruccion) instrucciones.get(j);
                if (sig.estaEliminada()) { continue; }

                if (sig.esEtiqueta() || sig.esGoto() || sig.esSaltoCondicional()
                    || sig.esRetorno() || sig.esLlamada()
                    || Instruccion.FUNCION.equals(sig.getOperador())
                    || Instruccion.FIN_FUNC.equals(sig.getOperador())) {
                    break;   /* fin del bloque basico */
                }

                if (lee(sig, destino)) { break; }   /* alguien lo uso */

                if (sig.asignaResultado() && destino.equals(sig.getResultado())) {
                    ins.eliminar("asignacion sobrescrita: '" + destino
                                 + "' se reasigna sin haberse leido");
                    porSobrescrita.add(ins);
                    break;
                }
            }
        }
    }

    /* ==============================================================
       4. VARIABLES NO UTILIZADAS

       Una instruccion que calcula un valor que nadie lee no influye en el
       resultado del programa. Se repite hasta que una pasada no encuentra
       nada: al eliminar  c = b + 2  puede quedar muerta  b = 10.
       ============================================================== */
    private void eliminarVariablesNoUtilizadas() {
        boolean huboCambios = true;

        while (huboCambios) {
            huboCambios = false;

            for (int i = 0; i < instrucciones.size(); i++) {
                Instruccion ins = (Instruccion) instrucciones.get(i);
                if (ins.estaEliminada())        { continue; }
                if (!ins.asignaResultado())     { continue; }
                if (ins.tieneEfectoColateral()) { continue; }

                String destino = ins.getResultado();
                if (observables.contains(destino)) { continue; }

                if (alguienLo(destino)) { continue; }

                ins.eliminar("variable no utilizada: a '" + destino
                             + "' se le asigna un valor que nadie lee");
                porNoUtilizada.add(ins);
                huboCambios = true;
            }
        }
    }

    /** true si alguna instruccion viva LEE ese nombre. */
    private boolean alguienLo(String nombre) {
        for (int i = 0; i < instrucciones.size(); i++) {
            Instruccion otra = (Instruccion) instrucciones.get(i);
            if (otra.estaEliminada()) { continue; }
            if (lee(otra, nombre))    { return true; }
        }
        return false;
    }

    private boolean lee(Instruccion ins, String nombre) {
        String[] leidos = ins.operandosLeidos();
        for (int i = 0; i < leidos.length; i++) {
            if (nombre.equals(leidos[i])) { return true; }
        }
        return false;
    }

    /* ==============================================================
       REPORTE EN CONSOLA
       ============================================================== */

    private static final String REGLA =
        "======================================================================";

    public void imprimirReporte() {
        System.out.println();
        System.out.println(REGLA);
        System.out.println(" OPTIMIZACION: ELIMINACION DE CODIGO MUERTO");
        System.out.println(REGLA);

        int total = porInalcanzable.size() + porRepetido.size()
                  + porSobrescrita.size() + porNoUtilizada.size();

        if (total == 0) {
            System.out.println(" No se encontro codigo muerto: las "
                             + instruccionesIniciales
                             + " instrucciones influyen en el resultado.");
            System.out.println(REGLA);
            return;
        }

        seccion("1. Instrucciones inalcanzables", porInalcanzable,
                "codigo situado despues de un salto incondicional");
        seccion("2. Calculos repetidos", porRepetido,
                "la misma operacion con los mismos operandos");
        seccion("3. Asignaciones sobrescritas", porSobrescrita,
                "un valor que se pisa antes de leerse");
        seccion("4. Variables no utilizadas", porNoUtilizada,
                "se les asigna un valor que nadie lee");

        int finales = vivas();
        double porcentaje = (instruccionesIniciales == 0) ? 0
                          : (100.0 * total / instruccionesIniciales);

        System.out.println();
        System.out.println(REGLA);
        System.out.println(" RESUMEN DE LA OPTIMIZACION");
        System.out.println(REGLA);
        System.out.println(String.format(" Instrucciones antes      : %d", instruccionesIniciales));
        System.out.println(String.format(" Instrucciones eliminadas : %d", total));
        System.out.println(String.format("   inalcanzables          : %d", porInalcanzable.size()));
        System.out.println(String.format("   calculos repetidos     : %d", porRepetido.size()));
        System.out.println(String.format("   asign. sobrescritas    : %d", porSobrescrita.size()));
        System.out.println(String.format("   variables no usadas    : %d", porNoUtilizada.size()));
        System.out.println(String.format(" Instrucciones despues    : %d", finales));
        System.out.println(String.format(" Reduccion                : %.1f%%", porcentaje));
        System.out.println(REGLA);
    }

    private void seccion(String titulo, ArrayList lista, String explicacion) {
        if (lista.isEmpty()) { return; }

        System.out.println();
        System.out.println(" " + titulo + "   (" + lista.size() + ")");
        System.out.println(" " + explicacion);
        for (int i = 0; i < lista.size(); i++) {
            Instruccion ins = (Instruccion) lista.get(i);
            System.out.println(String.format("   [linea %d]  %-28s  %s",
                                             ins.getLinea(),
                                             ins.toString(),
                                             ins.getMotivo()));
        }
    }

    private int vivas() {
        int n = 0;
        for (int i = 0; i < instrucciones.size(); i++) {
            if (!((Instruccion) instrucciones.get(i)).estaEliminada()) { n++; }
        }
        return n;
    }

    public int totalEliminadas() {
        return porInalcanzable.size() + porRepetido.size()
             + porSobrescrita.size() + porNoUtilizada.size();
    }
}
