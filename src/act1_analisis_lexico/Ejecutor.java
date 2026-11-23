package act1_analisis_lexico;

import java.io.File;
import java.io.IOException;

/**
 * CARGADOR Y LANZADOR DE EJECUTABLES .mve
 *
 * Esta clase NO compila nada. Recibe un archivo .mve ya generado, lo
 * carga y lo ejecuta, igual que el sistema operativo hace con un
 * ejecutable cualquiera: comprobar que el archivo es lo que dice ser,
 * repartir sus segmentos en memoria y saltar a la direccion de entrada.
 *
 * Que el programa se pueda correr SIN el compilador es justo lo que
 * demuestra que la fase de generacion de codigo final termino su
 * trabajo: a partir de aqui el fuente ya no hace falta.
 *
 * TRES MANERAS DE USARLA
 *
 *   1. En NetBeans, clic derecho sobre este archivo -> Run File.
 *      Ejecuta el que indique ARCHIVO_POR_OMISION, aqui abajo.
 *
 *   2. Con un argumento:
 *      Propiedades del proyecto -> Run -> Main Class = Ejecutor,
 *      Arguments = src/act1_analisis_lexico/maq_estadisticas.mve
 *
 *   3. Desde la terminal, en la carpeta del proyecto:
 *      java -cp build/classes act1_analisis_lexico.Ejecutor <archivo.mve>
 */
public class Ejecutor {

    /** El que se ejecuta cuando no se pasa ningun argumento. */
    private static final String ARCHIVO_POR_OMISION =
            "src/act1_analisis_lexico/maq_estadisticas.mve";

    private static final String REGLA =
        "======================================================================";

    public static void main(String[] args) {

        String ruta = (args.length > 0) ? args[0] : ARCHIVO_POR_OMISION;

        System.out.println(REGLA);
        System.out.println(" MV-Es  -  CARGADOR DE EJECUTABLES");
        System.out.println(" Archivo: " + ruta);
        System.out.println(REGLA);

        File archivo = new File(ruta);
        if (!archivo.exists()) {
            System.out.println();
            System.out.println("No existe el archivo " + ruta);
            System.out.println();
            System.out.println("Los .mve los produce AnalizadorSintactico al"
                             + " compilar un programa: se escriben junto al");
            System.out.println("fuente, con el mismo nombre y extension .mve."
                             + " Compila primero y vuelve a intentarlo.");
            return;
        }

        System.out.println(" Tamano : " + archivo.length() + " bytes");

        try {
            /* El cargador: comprueba el numero magico, lee los tamanos y
               coloca cada segmento donde le toca. */
            ArchivoEjecutable.Imagen imagen = ArchivoEjecutable.cargar(ruta);

            /* El entorno de ejecucion: registros a cero, pilas vacias y
               el contador de programa en la direccion de entrada. */
            MaquinaVirtual maquina = new MaquinaVirtual(imagen);
            maquina.ejecutar();

        } catch (IOException ex) {
            System.out.println();
            System.out.println("No se pudo cargar el ejecutable: "
                             + ex.getMessage());
            System.out.println();
            System.out.println("Si el mensaje habla del numero magico, el"
                             + " archivo no es un ejecutable de la MV-Es");
            System.out.println("o se genero con otra version del compilador."
                             + " Vuelve a compilar el fuente.");
        }
    }
}
