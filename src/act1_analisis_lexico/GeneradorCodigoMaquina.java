package act1_analisis_lexico;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * GENERACION DE CODIGO FINAL: de tres direcciones a codigo maquina.
 *
 * Es la ultima fase del compilador. Recibe el codigo intermedio ya
 * optimizado y produce instrucciones de la MV-Es, resolviendo por el
 * camino las tres cosas que el codigo intermedio daba por supuestas:
 *
 *   1. REGISTROS. El codigo intermedio usa tantos temporales como
 *      necesita; el procesador tiene siete. Lo resuelve BancoRegistros.
 *   2. DIRECCIONES. El codigo intermedio usa nombres; el procesador usa
 *      direcciones. Lo resuelve MapaMemoria.
 *   3. ESTRUCTURA. El codigo intermedio es una lista de metodos sin
 *      punto de entrada; un ejecutable necesita saber por donde empezar.
 *
 * ESTRUCTURA DEL PROGRAMA GENERADO
 *
 *     0x1000  [inicializacion de atributos y globales]
 *             CALL  <metodo de entrada>
 *             HALT
 *             [cuerpo de cada metodo]
 *
 * Lo que en el codigo intermedio esta fuera de todo 'func' es la
 * inicializacion estatica, y tiene que correr antes que nada. Despues
 * se llama al metodo de entrada: 'principal' si existe, si no
 * 'ejecutar', y si no, el primer metodo declarado.
 *
 * CONVENIO DE LLAMADA
 *
 *     el que llama   PUSH de cada argumento, en orden; CALL
 *     el llamado     POP de cada parametro, en orden inverso
 *     el retorno     el valor viaja en R8; RET
 *
 * Las variables locales NO viven en la pila sino en direcciones fijas,
 * cualificadas con el nombre del metodo para que dos metodos con una
 * variable llamada igual no compartan celda. Es la decision que hace el
 * generador simple y la que impide la recursion: dos activaciones del
 * mismo metodo usarian las mismas direcciones.
 */
public class GeneradorCodigoMaquina {

    private final ArrayList intermedio;      // instrucciones de tres direcciones
    private final TablaSimbolos tabla;
    private final MapaMemoria mapa = new MapaMemoria();

    private final ArrayList codigo = new ArrayList();   // InstruccionMaquina
    private final BancoRegistros banco;

    /** etiqueta -> indice de 'codigo' donde empieza lo que etiqueta. */
    private final Map etiquetaEnIndice = new HashMap();

    /** nombre del metodo -> sus parametros, en orden. */
    private final Map parametrosDe = new HashMap();

    /** pares "ambito.nombre" de todo lo declarado dentro de un metodo. */
    private final Set localesDeMetodo = new HashSet();

    /** Ultima instruccion intermedia que LEE cada nombre. */
    private final Map ultimaLectura = new HashMap();

    private final ArrayList metodos = new ArrayList();
    private int    indiceActual  = -1;
    private String metodoActual = null;
    private String entrada = null;

    public GeneradorCodigoMaquina(GeneradorCodigoIntermedio gen, TablaSimbolos tabla) {
        this.intermedio = vivas(gen.getInstrucciones());
        this.tabla      = tabla;
        this.banco      = new BancoRegistros(mapa, codigo);
    }

    public ArrayList  getCodigo() { return codigo; }
    public MapaMemoria getMapa()  { return mapa;   }
    public String     getEntrada(){ return entrada;}
    public BancoRegistros getBanco() { return banco; }

    private static ArrayList vivas(ArrayList todas) {
        ArrayList v = new ArrayList();
        for (int i = 0; i < todas.size(); i++) {
            Instruccion ins = (Instruccion) todas.get(i);
            if (!ins.estaEliminada()) { v.add(ins); }
        }
        return v;
    }

    /* ==============================================================
       GENERACION
       ============================================================== */

    public void generar() {
        prepararSimbolos();
        calcularUltimaLectura();
        elegirEntrada();

        /* --- Primera parte: lo que esta fuera de todo metodo --- */
        boolean dentro = false;
        for (int i = 0; i < intermedio.size(); i++) {
            Instruccion ins = (Instruccion) intermedio.get(i);
            if (Instruccion.FUNCION.equals(ins.getOperador()))  { dentro = true;  continue; }
            if (Instruccion.FIN_FUNC.equals(ins.getOperador())) { dentro = false; continue; }
            if (!dentro) { traducir(ins, i); }
        }
        indiceActual = intermedio.size();
        volcar();

        /* --- Arranque: llamar al metodo de entrada y detenerse --- */
        if (entrada != null) {
            InstruccionMaquina llamada = new InstruccionMaquina(
                InstruccionMaquina.CALL, 0, 0, InstruccionMaquina.DIRECCION,
                "punto de entrada del programa");
            llamada.setEtiqueta(entrada);
            codigo.add(llamada);
        }
        codigo.add(new InstruccionMaquina(InstruccionMaquina.HALT, 0, 0,
                   InstruccionMaquina.SIN_OPERANDO, "fin del programa"));

        /* --- Segunda parte: el cuerpo de cada metodo --- */
        dentro = false;
        for (int i = 0; i < intermedio.size(); i++) {
            Instruccion ins = (Instruccion) intermedio.get(i);
            String op = ins.getOperador();

            if (Instruccion.FUNCION.equals(op)) {
                dentro = true;
                metodoActual = ins.getResultado();
                banco.invalidarTodo();
                marcar(metodoActual);
                prologo(metodoActual);
                continue;
            }
            if (Instruccion.FIN_FUNC.equals(op)) {
                indiceActual = i;
                volcar();
                codigo.add(new InstruccionMaquina(InstruccionMaquina.RET, 0, 0,
                           InstruccionMaquina.SIN_OPERANDO,
                           "fin de " + ins.getResultado()));
                dentro = false;
                metodoActual = null;
                continue;
            }
            if (dentro) { traducir(ins, i); }
        }
    }

    /* --- El prologo recoge los argumentos que dejo el que llamo --- */
    private void prologo(String metodo) {
        ArrayList ps = (ArrayList) parametrosDe.get(metodo);
        if (ps == null || ps.isEmpty()) { return; }

        /* Se apilaron en orden, de modo que se desapilan al reves. */
        for (int k = ps.size() - 1; k >= 0; k--) {
            String nombre = ((Parametro) ps.get(k)).getNombre();
            int r = BancoRegistros.PRIMERO;
            codigo.add(new InstruccionMaquina(InstruccionMaquina.POP, r, 0,
                       InstruccionMaquina.SIN_OPERANDO,
                       "recoge el parametro " + nombre));
            codigo.add(new InstruccionMaquina(InstruccionMaquina.STORE, r,
                       direccion(nombre), InstruccionMaquina.DIRECCION,
                       nombre + " = argumento " + (k + 1)));
        }
        banco.invalidarTodo();
    }

    /* ==============================================================
       TRADUCCION DE UNA INSTRUCCION INTERMEDIA
       ============================================================== */

    private void traducir(Instruccion ins, int i) {
        indiceActual = i;
        String op = ins.getOperador();

        if (ins.esEtiqueta()) {
            volcar();
            marcar(ins.getResultado());
            return;
        }

        if (Instruccion.ASIGNA.equals(op))   { asignacion(ins);          }
        else if (ins.esGoto())               { salto(ins);               }
        else if (ins.esSaltoCondicional())   { saltoCondicional(ins);    }
        else if (Instruccion.PARAM.equals(op)) { parametro(ins);         }
        else if (ins.esLlamada())            { llamada(ins);             }
        else if (ins.esRetorno())            { retorno(ins);             }
        else if (Instruccion.LEER.equals(op)) { lectura(ins);            }
        else if (Instruccion.IMPRIMIR.equals(op)) { impresion(ins);      }
        else if (ins.getArg2() == null)      { unaria(ins);              }
        else                                 { binaria(ins);             }

        banco.liberarFijados();
        limpiarTemporalesMuertos(i);
    }

    /* --- x = y --- */
    private void asignacion(Instruccion ins) {
        String destino = ins.getResultado();
        String origen  = ins.getArg1();

        Integer literal = Literales.valorEntero(origen);
        if (literal != null) {
            int rd = banco.destino(clave(destino));
            emitir(InstruccionMaquina.LOADI, rd, literal.intValue(),
                   InstruccionMaquina.INMEDIATO, destino + " = " + origen);
            return;
        }
        if (Literales.esCadena(origen)) {
            int dir = mapa.direccionDeCadena(Literales.sinComillas(origen));
            int rd  = banco.destino(clave(destino));
            emitir(InstruccionMaquina.LOADI, rd, dir,
                   InstruccionMaquina.INMEDIATO, destino + " = cadena");
            return;
        }

        int ro = banco.cargar(clave(origen), "carga " + origen);

        /* COALESCENCIA DE COPIAS: si el origen es un temporal que ya no
           vuelve a leerse, no hace falta copiarlo a otro registro. Basta
           con que el registro pase a llamarse como el destino. */
        if (Literales.esTemporal(origen)
            && esUltimaLectura(origen, indiceActual)) {
            banco.anotar(ro, clave(destino));
            banco.contarCopiaAhorrada();
            return;
        }

        banco.fijar(ro);
        int rd = banco.destino(clave(destino));
        if (rd != ro) {
            emitir(InstruccionMaquina.MOVE, rd, ro,
                   InstruccionMaquina.REGISTRO, destino + " = " + origen);
        }
    }

    /* --- t = a op b --- */
    private void binaria(Instruccion ins) {
        String a = ins.getArg1(), b = ins.getArg2(), t = ins.getResultado();

        int ra = banco.cargar(clave(a), "carga " + a);
        banco.fijar(ra);
        int rb = banco.cargar(clave(b), "carga " + b);
        banco.fijar(rb);

        int rd = prepararDestino(t, a, ra);
        emitir(operacionDe(ins.getOperador()), rd, rb,
               InstruccionMaquina.REGISTRO,
               t + " = " + a + " " + ins.getOperador() + " " + b);
    }

    /* --- t = op a --- */
    private void unaria(Instruccion ins) {
        String a = ins.getArg1(), t = ins.getResultado();
        int ra = banco.cargar(clave(a), "carga " + a);
        banco.fijar(ra);

        int rd = prepararDestino(t, a, ra);
        int op = "!".equals(ins.getOperador()) ? InstruccionMaquina.NOT
                                               : InstruccionMaquina.NEG;
        emitir(op, rd, 0, InstruccionMaquina.SIN_OPERANDO,
               t + " = " + ins.getOperador() + a);
    }

    /**
     * Elige el registro destino de una operacion.
     *
     * Si el primer operando es un temporal que ya no vuelve a leerse, su
     * registro se reaprovecha: el resultado se escribe encima y se ahorra
     * un MOVE. Es la optimizacion que convierte
     *
     *     MOVE R2, R1 / ADD R2, R3       en        ADD R1, R3
     */
    private int prepararDestino(String t, String primerOperando, int ra) {
        if (Literales.esTemporal(primerOperando)) {
            banco.anotar(ra, clave(t));
            banco.contarCopiaAhorrada();
            return ra;
        }
        int rd = banco.destino(clave(t));
        if (rd != ra) {
            emitir(InstruccionMaquina.MOVE, rd, ra,
                   InstruccionMaquina.REGISTRO, "copia para operar");
        }
        return rd;
    }

    /* --- goto L --- */
    private void salto(Instruccion ins) {
        volcar();
        InstruccionMaquina m = new InstruccionMaquina(InstruccionMaquina.JMP,
            0, 0, InstruccionMaquina.DIRECCION, "goto " + ins.getResultado());
        m.setEtiqueta(ins.getResultado());
        codigo.add(m);
    }

    /* --- ifFalse c goto L  /  if c goto L --- */
    private void saltoCondicional(Instruccion ins) {
        int rc = banco.cargar(clave(ins.getArg1()), "carga la condicion");
        banco.fijar(rc);
        volcar();

        boolean siFalso = Instruccion.IF_FALSE.equals(ins.getOperador());
        InstruccionMaquina m = new InstruccionMaquina(
            siFalso ? InstruccionMaquina.JZ : InstruccionMaquina.JNZ,
            rc, 0, InstruccionMaquina.DIRECCION,
            (siFalso ? "ifFalse " : "if ") + ins.getArg1()
            + " goto " + ins.getResultado());
        m.setEtiqueta(ins.getResultado());
        codigo.add(m);
    }

    /* --- param x --- */
    private void parametro(Instruccion ins) {
        int r = banco.cargar(clave(ins.getArg1()), "carga el argumento");
        emitir(InstruccionMaquina.PUSH, r, 0, InstruccionMaquina.SIN_OPERANDO,
               "param " + ins.getArg1());
    }

    /* --- t = call f, n --- */
    private void llamada(Instruccion ins) {
        /* Convenio de registros: los salva QUIEN LLAMA. El metodo
           llamado usa los mismos siete registros, de modo que todo lo
           que siga haciendo falta despues tiene que estar en memoria. */
        volcar();

        InstruccionMaquina m = new InstruccionMaquina(InstruccionMaquina.CALL,
            0, 0, InstruccionMaquina.DIRECCION,
            "llama a " + ins.getArg1() + " con " + ins.getArg2() + " argumento(s)");
        m.setEtiqueta(ins.getArg1());
        codigo.add(m);

        if (ins.getResultado() != null) {
            int rd = banco.destino(clave(ins.getResultado()));
            emitir(InstruccionMaquina.MOVE, rd, BancoRegistros.RETORNO,
                   InstruccionMaquina.REGISTRO,
                   ins.getResultado() + " = valor devuelto");
        }
    }

    /* --- return [x] --- */
    private void retorno(Instruccion ins) {
        if (ins.getArg1() != null) {
            int r = banco.cargar(clave(ins.getArg1()), "carga el valor de retorno");
            banco.fijar(r);
            emitir(InstruccionMaquina.MOVE, BancoRegistros.RETORNO, r,
                   InstruccionMaquina.REGISTRO, "devuelve " + ins.getArg1());
        }
        volcar();
        codigo.add(new InstruccionMaquina(InstruccionMaquina.RET, 0, 0,
                   InstruccionMaquina.SIN_OPERANDO, "return"));
    }

    /* --- read x --- */
    private void lectura(Instruccion ins) {
        int rd = banco.destino(clave(ins.getResultado()));
        emitir(InstruccionMaquina.READ, rd, 0, InstruccionMaquina.SIN_OPERANDO,
               "lee " + ins.getResultado());
    }

    /* --- print x --- */
    private void impresion(Instruccion ins) {
        String x = ins.getArg1();
        if (Literales.esCadena(x)) {
            int dir = mapa.direccionDeCadena(Literales.sinComillas(x));
            emitir(InstruccionMaquina.PRINTS, 0, dir,
                   InstruccionMaquina.DIRECCION, "imprime un literal");
        } else {
            int r = banco.cargar(clave(x), "carga " + x);
            emitir(InstruccionMaquina.PRINT, r, 0,
                   InstruccionMaquina.SIN_OPERANDO, "imprime " + x);
        }
        /* Una sentencia 'imprimir' con varios elementos produce varios
           'print' SEGUIDOS en el codigo intermedio. Cuando la racha se
           acaba, la linea de salida se cierra. */
        if (!siguienteEsImpresion(indiceActual)) {
            emitir(InstruccionMaquina.NL, 0, 0,
                   InstruccionMaquina.SIN_OPERANDO, "fin de la linea");
        }
    }

    private boolean siguienteEsImpresion(int i) {
        if (i < 0 || i + 1 >= intermedio.size()) { return false; }
        Instruccion s = (Instruccion) intermedio.get(i + 1);
        return Instruccion.IMPRIMIR.equals(s.getOperador());
    }

    /* ==============================================================
       APOYOS
       ============================================================== */

    private void emitir(int op, int reg, int operando, int modo, String com) {
        codigo.add(new InstruccionMaquina(op, reg, operando, modo, com));
    }

    /**
     * Volcado de registros en una frontera de bloque basico.
     *
     * Antes de volcar se descartan los temporales que ya no vuelven a
     * leerse: guardarlos en memoria seria una instruccion por cada uno
     * que nadie va a usar jamas.
     */
    private void volcar() {
        limpiarTemporalesMuertos(indiceActual);
        banco.volcarTodo();
    }

    /** true si la instruccion i es la ultima que lee ese nombre. */
    private boolean esUltimaLectura(String nombre, int i) {
        Integer u = (Integer) ultimaLectura.get(nombre);
        return u != null && u.intValue() <= i;
    }

    private void marcar(String etiqueta) {
        etiquetaEnIndice.put(etiqueta, new Integer(codigo.size()));
    }

    private int direccion(String nombre) {
        return mapa.direccionDe(clave(nombre),
                                Literales.esTemporal(nombre) ? "Temporal" : "Variable");
    }

    /**
     * El nombre con el que una variable entra en el mapa de memoria.
     * Las locales y los parametros se cualifican con su metodo para que
     * dos metodos con una variable del mismo nombre no compartan celda.
     */
    private String clave(String nombre) {
        if (nombre == null || metodoActual == null)   { return nombre; }
        if (!Literales.esNombre(nombre))              { return nombre; }
        if (Literales.esTemporal(nombre))             { return nombre; }
        if (localesDeMetodo.contains(metodoActual + "." + nombre)) {
            return metodoActual + "." + nombre;
        }
        return nombre;
    }

    private static int operacionDe(String operador) {
        if ("+".equals(operador))  { return InstruccionMaquina.ADD;   }
        if ("-".equals(operador))  { return InstruccionMaquina.SUB;   }
        if ("*".equals(operador))  { return InstruccionMaquina.MUL;   }
        if ("/".equals(operador))  { return InstruccionMaquina.DIV;   }
        if ("%".equals(operador))  { return InstruccionMaquina.MOD;   }
        if ("<".equals(operador))  { return InstruccionMaquina.CMPLT; }
        if ("<=".equals(operador)) { return InstruccionMaquina.CMPLE; }
        if (">".equals(operador))  { return InstruccionMaquina.CMPGT; }
        if (">=".equals(operador)) { return InstruccionMaquina.CMPGE; }
        if ("==".equals(operador)) { return InstruccionMaquina.CMPEQ; }
        if ("!=".equals(operador)) { return InstruccionMaquina.CMPNE; }
        if ("&&".equals(operador)) { return InstruccionMaquina.AND;   }
        if ("||".equals(operador)) { return InstruccionMaquina.OR;    }
        return InstruccionMaquina.ADD;
    }

    /* --- Lo que el generador necesita saber de la tabla de simbolos --- */
    private void prepararSimbolos() {
        ArrayList todos = tabla.getTodos();
        for (int i = 0; i < todos.size(); i++) {
            Simbolo s = (Simbolo) todos.get(i);
            if (Simbolo.METODO.equals(s.getTipoSimbolo())) {
                parametrosDe.put(s.getId(), s.getParametros());
                if (!metodos.contains(s.getId())) { metodos.add(s.getId()); }
            } else if (parametroOLocal(s)) {
                localesDeMetodo.add(s.getAmbito() + "." + s.getId());
            }
        }
    }

    private static boolean parametroOLocal(Simbolo s) {
        String t = s.getTipoSimbolo();
        return Simbolo.PARAMETRO.equals(t)
            || (Simbolo.VARIABLE.equals(t) && !"GLOBAL".equals(s.getAmbito()));
    }

    /**
     * Un ejecutable necesita saber por donde empezar, y una clase de
     * C++Es no lo declara. El criterio, por orden:
     *
     *   1. el metodo 'principal', si existe
     *   2. el metodo 'ejecutar'
     *   3. el primer metodo SIN PARAMETROS, porque a la entrada del
     *      programa nadie le ha dejado argumentos en la pila
     *   4. el primero que haya, avisando de que espera argumentos
     */
    private void elegirEntrada() {
        if (metodos.contains("principal")) { entrada = "principal"; return; }
        if (metodos.contains("ejecutar"))  { entrada = "ejecutar";  return; }

        for (int i = 0; i < metodos.size(); i++) {
            String m = (String) metodos.get(i);
            ArrayList ps = (ArrayList) parametrosDe.get(m);
            if (ps == null || ps.isEmpty()) { entrada = m; return; }
        }
        entrada = metodos.isEmpty() ? null : (String) metodos.get(0);
    }

    /** true si el metodo de entrada espera argumentos que nadie le da. */
    public boolean entradaEsperaArgumentos() {
        if (entrada == null) { return false; }
        ArrayList ps = (ArrayList) parametrosDe.get(entrada);
        return ps != null && !ps.isEmpty();
    }

    /** Para cada nombre, el indice de la ultima instruccion que lo lee. */
    private void calcularUltimaLectura() {
        for (int i = 0; i < intermedio.size(); i++) {
            Instruccion ins = (Instruccion) intermedio.get(i);
            String[] leidos = ins.operandosLeidos();
            for (int k = 0; k < leidos.length; k++) {
                if (leidos[k] != null) {
                    ultimaLectura.put(leidos[k], new Integer(i));
                }
            }
        }
    }

    /**
     * Un temporal que ya no se vuelve a leer no necesita escribirse en
     * memoria: se olvida su registro sin volcarlo. Sin esto, cada
     * frontera de bloque basico generaria un STORE inutil por cada
     * temporal vivo.
     */
    private void limpiarTemporalesMuertos(int i) {
        for (int r = BancoRegistros.PRIMERO; r <= BancoRegistros.ULTIMO; r++) {
            String n = banco.nombreEn(r);
            if (n == null || !Literales.esTemporal(n)) { continue; }
            Integer ultima = (Integer) ultimaLectura.get(n);
            if (ultima == null || ultima.intValue() <= i) { banco.descartar(r); }
        }
    }

    /* ==============================================================
       DIRECCIONES Y RESOLUCION DE ETIQUETAS

       Se hace al final, cuando ya se sabe que instrucciones sobreviven
       a la optimizacion: la direccion de cada una depende de cuantas la
       preceden.
       ============================================================== */

    public void asignarDirecciones() {
        int dir = MapaMemoria.INICIO_CODIGO;
        for (int i = 0; i < codigo.size(); i++) {
            InstruccionMaquina m = (InstruccionMaquina) codigo.get(i);
            if (m.estaEliminada()) { m.setDireccion(-1); continue; }
            m.setDireccion(dir);
            dir += MapaMemoria.PALABRA;
        }

        /* Cada etiqueta vale la direccion de la primera instruccion VIVA
           que la sigue. */
        for (java.util.Iterator it = etiquetaEnIndice.entrySet().iterator();
             it.hasNext(); ) {
            Map.Entry e = (Map.Entry) it.next();
            int desde = ((Integer) e.getValue()).intValue();
            mapa.fijarDireccionDeCodigo((String) e.getKey(),
                                        primeraDireccionViva(desde, dir));
        }

        /* Y ahora se rellenan los operandos de los saltos. */
        for (int i = 0; i < codigo.size(); i++) {
            InstruccionMaquina m = (InstruccionMaquina) codigo.get(i);
            if (m.getEtiqueta() == null) { continue; }
            int destino = mapa.direccionDeCodigo(m.getEtiqueta());
            if (destino >= 0) { m.setOperando(destino); }
        }
    }

    private int primeraDireccionViva(int desde, int finDelCodigo) {
        for (int i = desde; i < codigo.size(); i++) {
            InstruccionMaquina m = (InstruccionMaquina) codigo.get(i);
            if (!m.estaEliminada()) { return m.getDireccion(); }
        }
        return finDelCodigo;
    }

    /** El indice de 'codigo' al que apunta una etiqueta, o -1. */
    public int indiceDeEtiqueta(String etiqueta) {
        Integer i = (Integer) etiquetaEnIndice.get(etiqueta);
        return (i == null) ? -1 : i.intValue();
    }

    /** Los indices que son destino de una etiqueta: barreras del optimizador. */
    public Set indicesEtiquetados() {
        Set s = new HashSet();
        s.addAll(etiquetaEnIndice.values());
        return s;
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
        System.out.println(" DIRECC.  BYTES        INSTRUCCION               ; QUE TRADUCE");
        System.out.println(
            "----------------------------------------------------------------------");

        int n = 0;
        for (int i = 0; i < codigo.size(); i++) {
            InstruccionMaquina m = (InstruccionMaquina) codigo.get(i);
            if (m.estaEliminada()) { continue; }
            etiquetasEn(i);
            n++;
            System.out.println("  " + m.comoLinea());
        }
        System.out.println(REGLA);
        System.out.println(" Instrucciones maquina: " + n
                         + "   |   Bytes de codigo: " + (n * MapaMemoria.PALABRA)
                         + "   |   Entrada: " + entrada);
        if (entradaEsperaArgumentos()) {
            System.out.println(" AVISO: el metodo de entrada '" + entrada
                + "' espera argumentos. El programa se genera igual, pero no"
                + " se puede ejecutar sin un metodo de entrada sin parametros"
                + " (llamalo 'ejecutar').");
        }
        System.out.println(REGLA);
    }

    /** Imprime, antes de la instruccion i, las etiquetas que apuntan a ella. */
    private void etiquetasEn(int i) {
        for (java.util.Iterator it = etiquetaEnIndice.entrySet().iterator();
             it.hasNext(); ) {
            Map.Entry e = (Map.Entry) it.next();
            if (((Integer) e.getValue()).intValue() == i) {
                System.out.println(e.getKey() + ":");
            }
        }
    }

    public int instruccionesVivas() {
        int n = 0;
        for (int i = 0; i < codigo.size(); i++) {
            if (!((InstruccionMaquina) codigo.get(i)).estaEliminada()) { n++; }
        }
        return n;
    }
}
