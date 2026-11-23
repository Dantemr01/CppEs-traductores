package act1_analisis_lexico;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

/**
 * Clase principal de la practica de ANALISIS SINTACTICO.
 *
 * Encadena las dos fases del compilador construidas hasta ahora:
 *
 *   archivo fuente  ->  CppLexer (analizador lexico)  ->  flujo de tokens
 *                   ->  ParserCppEs (analizador sintactico)  ->  validacion
 *
 * El parser no lee el archivo: le pide tokens al lexer conforme los va
 * necesitando. Por eso al constructor de ParserCppEs se le pasa el lexer.
 *
 * ORDEN DE EJECUCION EN NETBEANS
 *   1) GeneradorCupSintantico  -> genera sym.java y ParserCppEs.java
 *   2) GeneradorJFlexLexico    -> genera CppLexer.java
 *   3) Clean and Build
 *   4) AnalizadorSintactico    (esta clase)
 */
public class AnalizadorSintactico {

    private static final String ARCHIVO_POR_OMISION =
            "src/act1_analisis_lexico/maq_estadisticas.txt";

    /* Poner en true para ver tambien la lista de tokens del analizador lexico */
    private static final boolean MOSTRAR_TOKENS = false;

    /* Poner en false si solo se quiere generar el .mve, sin correrlo */
    private static final boolean EJECUTAR_AL_FINAL = true;

    public static void main(String[] args) {

        String ruta = (args.length > 0) ? args[0] : ARCHIVO_POR_OMISION;

        System.out.println("==================================================");
        System.out.println(" ANALIZADOR SINTACTICO Y SEMANTICO - LENGUAJE C++Es");
        System.out.println(" Generacion de CODIGO MAQUINA y ejecucion");
        System.out.println(" Archivo analizado: " + ruta);
        System.out.println("==================================================");
        System.out.println();

        try (Reader lector = new BufferedReader(
                new InputStreamReader(new FileInputStream(ruta), StandardCharsets.UTF_8))) {

            CppLexer lexer = new CppLexer(lector);
            lexer.setMostrarTokens(MOSTRAR_TOKENS);

            ParserCppEs parser = new ParserCppEs(lexer);

            /* parse() consume el flujo de tokens completo. Cada vez que una
               produccion se reduce, su accion imprime "Regla reconocida". */
            parser.parse();

            System.out.println();
            System.out.println("==================================================");
            System.out.println(" FIN DEL ANALISIS SINTACTICO");
            System.out.println(" Tokens leidos        : " + lexer.getTotalTokens());
            System.out.println(" Errores lexicos      : " + lexer.getTotalErrores());
            System.out.println(" Reglas reconocidas   : " + parser.getReglasReconocidas());
            System.out.println(" Errores recuperables : " + parser.getErroresRecuperables());
            System.out.println(" Errores fatales      : " + parser.getErroresFatales());
            System.out.println(" Recuperaciones       : " + parser.getRecuperaciones());
            System.out.println(" Errores semanticos   : " + parser.getErroresSemanticos()
                             + "   (tipos, ambito, control, metodos y clases)");
            System.out.println(" Advertencias semant. : " + parser.getAdvertenciasSemanticas()
                             + "   (sin uso desde que la aridad se reporta como error)");
            System.out.println("==================================================");

            boolean sintaxisValida = !parser.huboErrores() && lexer.getTotalErrores() == 0;
            boolean semanticaValida = parser.getErroresSemanticos() == 0;

            if (sintaxisValida && semanticaValida) {
                System.out.println(" RESULTADO: el archivo es VALIDO sintactica y semanticamente.");
            } else if (sintaxisValida) {
                System.out.println(" RESULTADO: la estructura es VALIDA, pero el archivo");
                System.out.println("            viola las reglas de tipos del lenguaje.");
            } else {
                System.out.println(" RESULTADO: la estructura del archivo NO es valida.");
            }
            System.out.println("==================================================");

            /* Detalle de los errores lexicos, si los hubo */
            if (lexer.getTotalErrores() > 0) {
                lexer.getManejadorErrores().imprimirResumen();
            }

            /* Reporte del analisis semantico y de la Tabla de Simbolos */
            parser.getTipos().imprimirResumen();
            parser.getTabla().imprimirTabla();

            /* ==========================================================
               CODIGO INTERMEDIO Y OPTIMIZACION

               Solo tiene sentido optimizar codigo bien formado: si el
               archivo trae errores, el codigo intermedio esta incompleto
               y el reporte no significaria nada.
               ========================================================== */
            GeneradorCodigoIntermedio codigo = parser.getCodigo();

            if (codigo.estaVacio()) {
                System.out.println();
                System.out.println("No se genero codigo intermedio: el archivo no"
                                 + " contiene instrucciones ejecutables.");

            } else if (!sintaxisValida) {
                System.out.println();
                System.out.println("Se omite la optimizacion: el codigo intermedio"
                                 + " esta incompleto por los errores sintacticos.");

            } else {
                codigo.imprimir("CODIGO INTERMEDIO DE TRES DIRECCIONES  (sin optimizar)");

                OptimizadorCodigo optimizador = new OptimizadorCodigo(codigo);
                optimizador.optimizar();
                optimizador.imprimirReporte();

                codigo.imprimir("CODIGO INTERMEDIO OPTIMIZADO");

                /* ======================================================
                   PRACTICA 15: DEL CODIGO INTERMEDIO AL CODIGO MAQUINA

                   Solo se genera codigo final si el programa paso TODAS
                   las fases de analisis. Traducir a codigo maquina un
                   programa que viola las reglas de tipos produciria un
                   ejecutable sin sentido.
                   ====================================================== */
                if (!semanticaValida) {
                    System.out.println();
                    System.out.println("Se omite la generacion de codigo maquina:"
                        + " el programa tiene errores semanticos.");
                    return;
                }

                GeneradorCodigoMaquina maquina =
                    new GeneradorCodigoMaquina(codigo, parser.getTabla());
                maquina.generar();

                OptimizadorMaquina mirilla = new OptimizadorMaquina(maquina);
                mirilla.optimizar();

                /* Las direcciones se asignan AL FINAL: cada instruccion
                   ocupa cuatro bytes, de modo que la direccion de cada
                   una depende de cuantas sobrevivieron. */
                maquina.asignarDirecciones();

                maquina.imprimir("CODIGO MAQUINA  (ensamblador de la MV-Es)");
                maquina.getMapa().imprimirTabla();
                mirilla.imprimirReporte();

                /* --- Archivo ejecutable --- */
                ArchivoEjecutable ejecutable = new ArchivoEjecutable(maquina);
                ejecutable.ensamblar();
                String destino = rutaDelEjecutable(ruta);
                ejecutable.escribir(destino);
                ejecutable.imprimirVolcado(destino, 8);

                /* --- Se carga y se ejecuta, para comprobarlo --- */
                if (EJECUTAR_AL_FINAL && !maquina.entradaEsperaArgumentos()) {
                    new MaquinaVirtual(ArchivoEjecutable.cargar(destino))
                        .ejecutar();
                }
            }

        } catch (IOException ex) {
            System.err.println("No se pudo leer el archivo: " + ruta);
            System.err.println("Detalle: " + ex.getMessage());

        } catch (Exception ex) {
            System.err.println("El analisis sintactico se interrumpio: " + ex.getMessage());
        }
    }

    /** El ejecutable se deja junto al fuente, con extension .mve */
    private static String rutaDelEjecutable(String fuente) {
        int punto = fuente.lastIndexOf('.');
        String base = (punto > 0) ? fuente.substring(0, punto) : fuente;
        return base + ".mve";
    }
}
