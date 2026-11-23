package act1_analisis_lexico;

import java.util.ArrayList;
import java.util.Set;

/**
 * OPTIMIZACION DE MIRILLA  (peephole)
 *
 * El generador traduce cada instruccion intermedia por separado, y esa
 * independencia deja costuras: una instruccion guarda un valor en
 * memoria y la siguiente lo vuelve a leer, un MOVE copia un registro
 * sobre si mismo, un salto va a la instruccion que ya venia detras.
 *
 * Esta fase mira el codigo maquina por una ventana de dos o tres
 * instrucciones y sustituye los patrones que se pueden hacer con menos.
 * Es la "optimizacion de instrucciones" que pide la practica, y es
 * distinta de la de la practica anterior: alli se eliminaba codigo que
 * no influia en el resultado; aqui se eliminan instrucciones que SI
 * influyen, pero cuyo efecto ya esta conseguido.
 *
 * LA REGLA QUE NO SE PUEDE ROMPER
 *
 * Ningun patron puede cruzar una etiqueta. Si a la segunda instruccion
 * de un par se puede llegar por un salto, la primera pudo no haberse
 * ejecutado, y el razonamiento "esto ya lo hizo la anterior" deja de
 * valer. Por eso el optimizador recibe los indices etiquetados y los
 * trata como barrera.
 */
public class OptimizadorMaquina {

    private final ArrayList codigo;
    private final Set barreras;      // indices a los que apunta una etiqueta
    private final GeneradorCodigoMaquina generador;

    private final ArrayList porRecarga   = new ArrayList();
    private final ArrayList porCopiaNula = new ArrayList();
    private final ArrayList porSaltoNulo = new ArrayList();
    private final ArrayList porDuplicada = new ArrayList();

    private int antes = 0;

    public OptimizadorMaquina(GeneradorCodigoMaquina generador) {
        this.generador = generador;
        this.codigo    = generador.getCodigo();
        this.barreras  = generador.indicesEtiquetados();
    }

    public void optimizar() {
        antes = generador.instruccionesVivas();
        eliminarCopiasNulas();
        eliminarRecargas();
        eliminarAlmacenamientosDuplicados();
        eliminarSaltosALaSiguiente();
    }

    /* ==============================================================
       1. MOVE Rx, Rx
       ============================================================== */
    private void eliminarCopiasNulas() {
        for (int i = 0; i < codigo.size(); i++) {
            InstruccionMaquina m = (InstruccionMaquina) codigo.get(i);
            if (m.estaEliminada()) { continue; }
            if (m.getOperacion() == InstruccionMaquina.MOVE
                && m.getRegistro() == m.getOperando()) {
                m.eliminar("copia de un registro sobre si mismo");
                porCopiaNula.add(m);
            }
        }
    }

    /* ==============================================================
       2. STORE dir, Rx  seguido de  LOAD Ry, dir

       El valor ya esta en Rx. Si el destino es el mismo registro, la
       carga sobra; si es otro, basta copiar registro a registro, que no
       toca memoria.
       ============================================================== */
    private void eliminarRecargas() {
        for (int i = 0; i < codigo.size(); i++) {
            InstruccionMaquina a = (InstruccionMaquina) codigo.get(i);
            if (a.estaEliminada()) { continue; }

            /* Tras un STORE o un LOAD, el registro y la direccion tienen
               el mismo valor. */
            boolean guarda = a.getOperacion() == InstruccionMaquina.STORE;
            boolean carga  = a.getOperacion() == InstruccionMaquina.LOAD;
            if (!guarda && !carga) { continue; }

            int fuente    = a.getRegistro();
            int direccion = a.getOperando();

            /* Se avanza mientras el par registro-direccion siga siendo
               valido y no se salga del bloque basico. */
            for (int j = siguienteViva(i); j >= 0; j = siguienteViva(j)) {
                if (barreras.contains(new Integer(j))) { break; }
                InstruccionMaquina b = (InstruccionMaquina) codigo.get(j);
                if (b.esSalto()) { break; }

                if (b.getOperacion() == InstruccionMaquina.LOAD
                    && b.getOperando() == direccion) {
                    if (b.getRegistro() == fuente) {
                        b.eliminar("recarga inutil: el valor sigue en R" + fuente);
                        porRecarga.add(b);
                        continue;
                    }
                    InstruccionMaquina copia = new InstruccionMaquina(
                        InstruccionMaquina.MOVE, b.getRegistro(), fuente,
                        InstruccionMaquina.REGISTRO,
                        b.getComentario() + " (ya estaba en R" + fuente + ")");
                    codigo.set(j, copia);
                    porRecarga.add(copia);
                    continue;
                }

                /* La relacion se rompe si cambia el registro... */
                if (escribeRegistro(b, fuente)) { break; }
                /* ...o si alguien escribe en esa direccion. */
                if (b.getOperacion() == InstruccionMaquina.STORE
                    && b.getOperando() == direccion) { break; }
            }
        }
    }

    /** true si la instruccion MODIFICA el registro r (no solo lo lee). */
    private static boolean escribeRegistro(InstruccionMaquina m, int r) {
        if (m.getRegistro() != r) { return false; }
        int op = m.getOperacion();
        return op != InstruccionMaquina.STORE
            && op != InstruccionMaquina.PUSH
            && op != InstruccionMaquina.PRINT
            && op != InstruccionMaquina.JZ
            && op != InstruccionMaquina.JNZ;
    }

    /* ==============================================================
       3. Dos STORE seguidos a la misma direccion
       ============================================================== */
    private void eliminarAlmacenamientosDuplicados() {
        for (int i = 0; i < codigo.size(); i++) {
            InstruccionMaquina a = (InstruccionMaquina) codigo.get(i);
            if (a.estaEliminada()) { continue; }
            if (a.getOperacion() != InstruccionMaquina.STORE) { continue; }

            int j = siguienteViva(i);
            if (j < 0 || barreras.contains(new Integer(j))) { continue; }

            InstruccionMaquina b = (InstruccionMaquina) codigo.get(j);
            if (b.getOperacion() == InstruccionMaquina.STORE
                && b.getOperando() == a.getOperando()
                && b.getRegistro() == a.getRegistro()) {
                b.eliminar("ya se habia guardado el mismo registro ahi");
                porDuplicada.add(b);
            }
        }
    }

    /* ==============================================================
       4. JMP a la instruccion que ya venia detras

       Lo produce el cierre de un 'si/sino': el salto que salta el bloque
       del 'sino' a veces cae justo en la instruccion siguiente.
       ============================================================== */
    private void eliminarSaltosALaSiguiente() {
        for (int i = 0; i < codigo.size(); i++) {
            InstruccionMaquina m = (InstruccionMaquina) codigo.get(i);
            if (m.estaEliminada()) { continue; }
            if (m.getOperacion() != InstruccionMaquina.JMP) { continue; }
            if (m.getEtiqueta() == null) { continue; }

            int destino = generador.indiceDeEtiqueta(m.getEtiqueta());
            if (destino < 0) { continue; }

            /* ¿La etiqueta apunta justo a la siguiente instruccion viva? */
            if (primeraVivaDesde(destino) == siguienteViva(i)) {
                m.eliminar("salto a la instruccion siguiente");
                porSaltoNulo.add(m);
            }
        }
    }

    /* ==============================================================
       APOYOS
       ============================================================== */

    private int siguienteViva(int i) {
        for (int k = i + 1; k < codigo.size(); k++) {
            if (!((InstruccionMaquina) codigo.get(k)).estaEliminada()) { return k; }
        }
        return -1;
    }

    private int primeraVivaDesde(int i) {
        for (int k = i; k < codigo.size(); k++) {
            if (!((InstruccionMaquina) codigo.get(k)).estaEliminada()) { return k; }
        }
        return -1;
    }

    /* ==============================================================
       REPORTE
       ============================================================== */

    private static final String REGLA =
        "======================================================================";

    public void imprimirReporte() {
        System.out.println();
        System.out.println(REGLA);
        System.out.println(" OPTIMIZACION DE INSTRUCCIONES  (mirilla)");
        System.out.println(REGLA);

        int total = porRecarga.size() + porCopiaNula.size()
                  + porSaltoNulo.size() + porDuplicada.size();

        if (total == 0) {
            System.out.println(" No se encontro ningun patron mejorable en las "
                             + antes + " instrucciones.");
            System.out.println(REGLA);
            ahorrosDeGeneracion();
            return;
        }

        seccion("1. Copias de un registro sobre si mismo", porCopiaNula);
        seccion("2. Recargas desde memoria de un valor que esta en registro",
                porRecarga);
        seccion("3. Almacenamientos duplicados", porDuplicada);
        seccion("4. Saltos a la instruccion siguiente", porSaltoNulo);

        int despues = generador.instruccionesVivas();
        System.out.println();
        System.out.println(REGLA);
        System.out.println(" RESUMEN DE LA OPTIMIZACION DE INSTRUCCIONES");
        System.out.println(REGLA);
        System.out.println(" Instrucciones antes      : " + antes);
        System.out.println(" Instrucciones eliminadas : " + total);
        System.out.println("   copias nulas           : " + porCopiaNula.size());
        System.out.println("   recargas               : " + porRecarga.size());
        System.out.println("   almacen. duplicados    : " + porDuplicada.size());
        System.out.println("   saltos nulos           : " + porSaltoNulo.size());
        System.out.println(" Instrucciones despues    : " + despues);
        if (antes > 0) {
            System.out.println(" Reduccion                : "
                + String.format("%.1f%%", new Double(100.0 * total / antes)));
        }
        System.out.println(REGLA);
        ahorrosDeGeneracion();
    }

    /**
     * La mirilla encuentra poco porque el generador ya evita casi todo
     * el desperdicio mientras traduce. Estas son esas otras economias,
     * que no aparecen como instrucciones eliminadas porque nunca
     * llegaron a emitirse.
     */
    public void ahorrosDeGeneracion() {
        BancoRegistros b = generador.getBanco();
        System.out.println();
        System.out.println(REGLA);
        System.out.println(" ECONOMIAS CONSEGUIDAS DURANTE LA GENERACION");
        System.out.println(REGLA);
        System.out.println(" Cargas evitadas (el valor ya estaba en un registro) : "
                         + b.getCargasEvitadas());
        System.out.println(" Copias ahorradas (reuso del registro de un temporal): "
                         + b.getCopiasAhorradas());
        System.out.println(" Guardados evitados (temporal que ya nadie lee)      : "
                         + b.getGuardadosEvitados());
        System.out.println(" Desalojos de registro, 'spill'                      : "
                         + b.getDesalojos());
        System.out.println(" Instrucciones que esas economias ahorraron          : "
                         + (b.getCargasEvitadas() + b.getCopiasAhorradas()
                            + b.getGuardadosEvitados()));
        System.out.println(REGLA);
    }

    private void seccion(String titulo, ArrayList lista) {
        if (lista.isEmpty()) { return; }
        System.out.println();
        System.out.println(" " + titulo + "   (" + lista.size() + ")");
        for (int i = 0; i < lista.size(); i++) {
            InstruccionMaquina m = (InstruccionMaquina) lista.get(i);
            System.out.println(String.format("   %-26s %s",
                m.enEnsamblador(), m.getMotivo()));
        }
    }
}
