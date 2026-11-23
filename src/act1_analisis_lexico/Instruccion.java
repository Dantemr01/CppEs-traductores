package act1_analisis_lexico;

/**
 * Una instruccion de CODIGO INTERMEDIO DE TRES DIRECCIONES.
 *
 * Se representa como un CUADRUPLO: operador, dos operandos y un destino.
 * De ahi el nombre de "tres direcciones": como maximo se mencionan tres
 * ubicaciones, dos de origen y una de destino.
 *
 *     operador   arg1    arg2    resultado      se imprime como
 *     --------   ----    ----    ---------      ---------------
 *     +          a       b       t1             t1 = a + b
 *     =          b       -       x              x = b
 *     goto       -       -       L2             goto L2
 *     ifFalse    t1      -       L3             ifFalse t1 goto L3
 *     label      -       -       L1             L1:
 *     param      x       -       -              param x
 *     call       sumar   2       t4             t4 = call sumar, 2
 *     return     t5      -       -              return t5
 *
 * Guardar los campos por separado, y no una cadena ya formateada, es lo
 * que permite que el optimizador analice el codigo: para saber si dos
 * instrucciones calculan lo mismo hay que comparar operador y operandos,
 * no texto.
 */
public class Instruccion {

    /* ---- Operadores de control y de servicio ---- */
    public static final String ASIGNA   = "=";
    public static final String ETIQUETA = "label";
    public static final String GOTO     = "goto";
    public static final String IF_FALSE = "ifFalse";
    public static final String IF_CIERTO= "if";
    public static final String PARAM    = "param";
    public static final String LLAMADA  = "call";
    public static final String RETORNO  = "return";
    public static final String LEER     = "read";
    public static final String IMPRIMIR = "print";
    public static final String FUNCION  = "func";
    public static final String FIN_FUNC = "endfunc";

    private final String operador;
    private String       arg1;
    private String       arg2;
    private String       resultado;

    /** Linea del archivo fuente de la que proviene, para el reporte. */
    private final int linea;

    /** Marca que pone el optimizador. No altera la ejecucion. */
    private boolean eliminada = false;
    private String  motivo    = null;

    public Instruccion(String operador, String arg1, String arg2,
                       String resultado, int linea) {
        this.operador  = operador;
        this.arg1      = arg1;
        this.arg2      = arg2;
        this.resultado = resultado;
        this.linea     = linea;
    }

    public String getOperador()  { return operador;  }
    public String getArg1()      { return arg1;      }
    public String getArg2()      { return arg2;      }
    public String getResultado() { return resultado; }
    public int    getLinea()     { return linea;     }

    public void setResultado(String r) { resultado = r; }

    /**
     * Reemplaza un operando LEIDO por otro. Lo usa el optimizador cuando
     * descubre que un calculo ya estaba hecho en otro temporal: en lugar
     * de recalcularlo, las instrucciones siguientes pasan a leer aquel.
     */
    public void sustituirOperando(String viejo, String nuevo) {
        if (esEtiqueta() || esGoto()) { return; }
        if (viejo.equals(arg1)) { arg1 = nuevo; }
        if (viejo.equals(arg2)) { arg2 = nuevo; }
    }

    public boolean estaEliminada() { return eliminada; }
    public String  getMotivo()     { return motivo;    }

    public void eliminar(String motivo) {
        this.eliminada = true;
        this.motivo    = motivo;
    }

    /* ==============================================================
       CLASIFICACION, PARA EL OPTIMIZADOR
       ============================================================== */

    public boolean esEtiqueta()  { return ETIQUETA.equals(operador); }
    public boolean esGoto()      { return GOTO.equals(operador);     }
    public boolean esRetorno()   { return RETORNO.equals(operador);  }
    public boolean esLlamada()   { return LLAMADA.equals(operador);  }

    /** Salto condicional: puede continuar o saltar. */
    public boolean esSaltoCondicional() {
        return IF_FALSE.equals(operador) || IF_CIERTO.equals(operador);
    }

    /** Transfiere el control sin posibilidad de continuar en la siguiente. */
    public boolean cortaElFlujo() {
        return esGoto() || esRetorno();
    }

    /** true si la instruccion escribe en 'resultado'. */
    public boolean asignaResultado() {
        if (resultado == null)      { return false; }
        if (esEtiqueta() || esGoto()
            || esSaltoCondicional()
            || PARAM.equals(operador)
            || IMPRIMIR.equals(operador)
            || RETORNO.equals(operador)
            || FUNCION.equals(operador)
            || FIN_FUNC.equals(operador)) { return false; }
        return true;
    }

    /**
     * true si quitarla cambiaria el comportamiento aunque su resultado no
     * se use. Una llamada puede imprimir o modificar un atributo, de modo
     * que nunca se elimina por "resultado no utilizado".
     */
    public boolean tieneEfectoColateral() {
        return esLlamada()
            || IMPRIMIR.equals(operador)
            || LEER.equals(operador)
            || PARAM.equals(operador);
    }

    /** true si es un calculo puro: mismo operador y operandos, mismo valor. */
    public boolean esCalculoPuro() {
        return asignaResultado()
            && !tieneEfectoColateral()
            && arg2 != null
            && !ASIGNA.equals(operador);
    }

    /** "a + b", la clave con la que se detecta un calculo repetido. */
    public String claveDelCalculo() {
        return arg1 + " " + operador + " " + arg2;
    }

    /* ==============================================================
       OPERANDOS LEIDOS
       ============================================================== */

    /** Los nombres que la instruccion LEE (no los que escribe). */
    public String[] operandosLeidos() {
        if (esEtiqueta() || esGoto() || FUNCION.equals(operador)
            || FIN_FUNC.equals(operador)) {
            return new String[0];
        }
        if (esSaltoCondicional() || PARAM.equals(operador)
            || IMPRIMIR.equals(operador) || RETORNO.equals(operador)) {
            return (arg1 == null) ? new String[0] : new String[] { arg1 };
        }
        if (LEER.equals(operador)) { return new String[0]; }

        if (arg1 != null && arg2 != null) { return new String[] { arg1, arg2 }; }
        if (arg1 != null)                 { return new String[] { arg1 };       }
        return new String[0];
    }

    /* ==============================================================
       IMPRESION
       ============================================================== */

    @Override
    public String toString() {
        if (esEtiqueta())              { return resultado + ":";                      }
        if (esGoto())                  { return "goto " + resultado;                  }
        if (IF_FALSE.equals(operador)) { return "ifFalse " + arg1 + " goto " + resultado; }
        if (IF_CIERTO.equals(operador)){ return "if " + arg1 + " goto " + resultado;   }
        if (PARAM.equals(operador))    { return "param " + arg1;                      }
        if (IMPRIMIR.equals(operador)) { return "print " + arg1;                       }
        if (LEER.equals(operador))     { return "read " + resultado;                   }
        if (FUNCION.equals(operador))  { return "func " + resultado + ":";             }
        if (FIN_FUNC.equals(operador)) { return "endfunc " + resultado;                }

        if (RETORNO.equals(operador)) {
            return (arg1 == null) ? "return" : ("return " + arg1);
        }
        if (esLlamada()) {
            String llamada = "call " + arg1 + ", " + arg2;
            return (resultado == null) ? llamada : (resultado + " = " + llamada);
        }
        if (ASIGNA.equals(operador))   { return resultado + " = " + arg1;              }

        /* Unaria: t1 = -x   |   Binaria: t1 = a + b */
        if (arg2 == null) { return resultado + " = " + operador + arg1;                }
        return resultado + " = " + arg1 + " " + operador + " " + arg2;
    }

    /** Las etiquetas van al margen; el resto, sangrado. */
    public String comoLinea() {
        return esEtiqueta() ? toString() : ("    " + toString());
    }
}
