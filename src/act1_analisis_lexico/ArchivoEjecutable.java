package act1_analisis_lexico;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;

/**
 * EL ARCHIVO EJECUTABLE
 *
 * Un listado en ensamblador todavia no es algo que un sistema pueda
 * cargar y correr. Falta empaquetarlo: escribir los bytes de las
 * instrucciones, los valores iniciales de los datos y, delante de todo,
 * una CABECERA que diga que es el archivo y como repartirlo en memoria.
 *
 * FORMATO .mve   (MV-Es ejecutable)
 *
 *   desplaz.  bytes  campo
 *   --------  -----  ------------------------------------------------
 *   0         4      numero magico, "CPES" en ASCII
 *   4         2      version del formato
 *   6         2      instrucciones del segmento de codigo
 *   8         2      palabras del segmento de datos
 *   10        2      cantidad de cadenas
 *   12        2      direccion de entrada
 *   14        2      reservado
 *   16        ...    SEGMENTO DE CODIGO   (4 bytes por instruccion)
 *   ...       ...    SEGMENTO DE DATOS    (4 bytes por palabra)
 *   ...       ...    TABLA DE CADENAS     (2 bytes de longitud + texto)
 *
 * El numero magico es lo primero que mira un cargador real: si no
 * coincide, el archivo no es de este formato y se rechaza antes de
 * intentar ejecutarlo. Los tamanos permiten al cargador reservar la
 * memoria exacta y saber donde empieza cada segmento sin recorrerlo.
 */
public class ArchivoEjecutable {

    public static final String MAGIA   = "CPES";
    public static final int    VERSION = 1;
    public static final int    CABECERA = 16;

    private final ArrayList   codigo;     // InstruccionMaquina
    private final MapaMemoria mapa;
    private final int         entrada;

    private byte[] bytes = null;

    public ArchivoEjecutable(GeneradorCodigoMaquina generador) {
        this.codigo  = generador.getCodigo();
        this.mapa    = generador.getMapa();
        this.entrada = MapaMemoria.INICIO_CODIGO;   // la inicializacion va primero
    }

    /* ==============================================================
       ENSAMBLADO
       ============================================================== */

    /** Convierte el listado en la secuencia de bytes del archivo. */
    public byte[] ensamblar() {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();

        ArrayList vivas = new ArrayList();
        for (int i = 0; i < codigo.size(); i++) {
            InstruccionMaquina m = (InstruccionMaquina) codigo.get(i);
            if (!m.estaEliminada()) { vivas.add(m); }
        }

        int[]     datos   = mapa.valoresIniciales();
        ArrayList cadenas = mapa.listaDeCadenas();

        /* --- Cabecera --- */
        for (int i = 0; i < 4; i++) { salida.write(MAGIA.charAt(i)); }
        escribir16(salida, VERSION);
        escribir16(salida, vivas.size());
        escribir16(salida, datos.length);
        escribir16(salida, cadenas.size());
        escribir16(salida, entrada);
        escribir16(salida, 0);

        /* --- Segmento de codigo --- */
        for (int i = 0; i < vivas.size(); i++) {
            byte[] b = ((InstruccionMaquina) vivas.get(i)).codificar();
            salida.write(b, 0, b.length);
        }

        /* --- Segmento de datos --- */
        for (int i = 0; i < datos.length; i++) { escribir32(salida, datos[i]); }

        /* --- Tabla de cadenas --- */
        for (int i = 0; i < cadenas.size(); i++) {
            String s = (String) cadenas.get(i);
            byte[] t;
            try { t = s.getBytes("UTF-8"); }
            catch (java.io.UnsupportedEncodingException e) { t = s.getBytes(); }
            escribir16(salida, t.length);
            salida.write(t, 0, t.length);
        }

        bytes = salida.toByteArray();
        return bytes;
    }

    private static void escribir16(ByteArrayOutputStream s, int v) {
        s.write((v >> 8) & 0xFF);
        s.write(v & 0xFF);
    }

    private static void escribir32(ByteArrayOutputStream s, int v) {
        s.write((v >> 24) & 0xFF);
        s.write((v >> 16) & 0xFF);
        s.write((v >> 8)  & 0xFF);
        s.write(v & 0xFF);
    }

    /* ==============================================================
       ESCRITURA EN DISCO
       ============================================================== */

    public void escribir(String ruta) throws IOException {
        if (bytes == null) { ensamblar(); }
        FileOutputStream f = new FileOutputStream(ruta);
        try { f.write(bytes); } finally { f.close(); }
    }

    public int tamano() {
        if (bytes == null) { ensamblar(); }
        return bytes.length;
    }

    /* ==============================================================
       VOLCADO HEXADECIMAL
       ============================================================== */

    private static final String REGLA =
        "======================================================================";

    /** Muestra la cabecera interpretada y los primeros bytes en crudo. */
    public void imprimirVolcado(String ruta, int lineas) {
        if (bytes == null) { ensamblar(); }

        System.out.println();
        System.out.println(REGLA);
        System.out.println(" ARCHIVO EJECUTABLE GENERADO");
        System.out.println(REGLA);
        System.out.println(" Archivo   : " + ruta);
        System.out.println(" Tamano    : " + bytes.length + " bytes");
        System.out.println();
        System.out.println(" Cabecera:");
        System.out.println("   numero magico     : " + MAGIA
                         + "   (" + hex(0, 4) + ")");
        System.out.println("   version           : " + leer16(4));
        System.out.println("   instrucciones     : " + leer16(6)
                         + "   (" + (leer16(6) * 4) + " bytes de codigo)");
        System.out.println("   palabras de datos : " + leer16(8)
                         + "   (" + (leer16(8) * 4) + " bytes de datos)");
        System.out.println("   cadenas           : " + leer16(10));
        System.out.println("   direccion entrada : "
                         + String.format("0x%04X", new Integer(leer16(12))));
        System.out.println();
        System.out.println(" Volcado hexadecimal:");

        int total = Math.min(bytes.length, lineas * 16);
        for (int i = 0; i < total; i += 16) {
            StringBuilder h = new StringBuilder();
            StringBuilder t = new StringBuilder();
            for (int k = i; k < i + 16 && k < bytes.length; k++) {
                h.append(String.format("%02X ", new Integer(bytes[k] & 0xFF)));
                int c = bytes[k] & 0xFF;
                t.append((c >= 32 && c < 127) ? (char) c : '.');
            }
            System.out.println(String.format("   %04X  %-48s |%s|",
                new Integer(i), h.toString(), t.toString()));
        }
        if (total < bytes.length) {
            System.out.println("   ...   (" + (bytes.length - total)
                             + " bytes mas)");
        }
        System.out.println(REGLA);
    }

    private int leer16(int i) {
        return ((bytes[i] & 0xFF) << 8) | (bytes[i + 1] & 0xFF);
    }

    private String hex(int desde, int n) {
        StringBuilder s = new StringBuilder();
        for (int i = desde; i < desde + n; i++) {
            s.append(String.format("%02X", new Integer(bytes[i] & 0xFF)));
            if (i < desde + n - 1) { s.append(' '); }
        }
        return s.toString();
    }

    /* ==============================================================
       CARGA

       Lo que hace un cargador del sistema operativo: comprobar el
       numero magico, leer los tamanos y colocar cada segmento en su
       sitio de la memoria.
       ============================================================== */

    public static class Imagen {
        public int[]    codigo;      // instrucciones ya codificadas (4 bytes)
        public int[]    datos;
        public String[] cadenas;
        public int      entrada;
    }

    public static Imagen cargar(String ruta) throws IOException {
        DataInputStream in = new DataInputStream(new FileInputStream(ruta));
        try {
            byte[] magia = new byte[4];
            in.readFully(magia);
            if (!MAGIA.equals(new String(magia, "UTF-8"))) {
                throw new IOException("el archivo no es un ejecutable MV-Es"
                                    + " (numero magico incorrecto)");
            }
            int version = in.readUnsignedShort();
            if (version != VERSION) {
                throw new IOException("version de formato no soportada: " + version);
            }
            int nCodigo  = in.readUnsignedShort();
            int nDatos   = in.readUnsignedShort();
            int nCadenas = in.readUnsignedShort();

            Imagen img = new Imagen();
            img.entrada = in.readUnsignedShort();
            in.readUnsignedShort();                 // reservado

            img.codigo = new int[nCodigo];
            for (int i = 0; i < nCodigo; i++) { img.codigo[i] = in.readInt(); }

            img.datos = new int[nDatos];
            for (int i = 0; i < nDatos; i++) { img.datos[i] = in.readInt(); }

            img.cadenas = new String[nCadenas];
            for (int i = 0; i < nCadenas; i++) {
                int largo = in.readUnsignedShort();
                byte[] t = new byte[largo];
                in.readFully(t);
                img.cadenas[i] = new String(t, "UTF-8");
            }
            return img;
        } finally {
            in.close();
        }
    }
}
