package org.example;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Todas las operaciones con la base de datos.
 * Esta clase no escribe nada por pantalla: devuelve resultados y el menú decide qué mostrar.
 */
public class GestorBD {

    private final ConexionBD conexion;

    /**
     * @param conexion gestor de conexiones con SQLite o MySQL
     */
    public GestorBD(ConexionBD conexion) {
        this.conexion = conexion;
    }

    /**
     * Unifica el formato de una matrícula o un DNI: sin espacios y en mayúsculas.
     * @param texto matrícula o DNI tal como lo escribe el usuario
     * @return el texto normalizado
     */
    public static String normalizar(String texto) {
        return texto.trim().toUpperCase();
    }

    // ==================== OPCIÓN 2: CREAR TABLAS ====================

    /**
     * Crea las tablas si no existen y, en MySQL, el procedimiento almacenado.
     * @throws SQLException si falla alguna sentencia
     */
    public void crearTablas() throws SQLException {
        try (Connection conn = conexion.getConexion();
             Statement st = conn.createStatement()) {
            // el orden importa: propietarios primero, porque coches y traspasos apuntan a ella
            if (conexion.esMysql()) {
                st.execute(SentenciasSQL.CREAR_PROPIETARIOS_MYSQL);
                st.execute(SentenciasSQL.CREAR_COCHES);
                st.execute(SentenciasSQL.CREAR_TRASPASOS_MYSQL);
                // el procedimiento solo existe en MySQL
                st.execute(SentenciasSQL.BORRAR_PROCEDIMIENTO);
                st.execute(SentenciasSQL.CREAR_PROCEDIMIENTO);
            } else {
                st.execute(SentenciasSQL.CREAR_PROPIETARIOS_SQLITE);
                st.execute(SentenciasSQL.CREAR_COCHES);
                st.execute(SentenciasSQL.CREAR_TRASPASOS_SQLITE);
            }
        }
    }

    // ==================== OPCIÓN 3: PROPIETARIOS ====================

    /**
     * Da de alta un propietario.
     * @param dni DNI del propietario (único)
     * @param nombre nombre
     * @param apellidos apellidos
     * @param telefono teléfono, o null si no tiene
     * @return true si se ha registrado, false si ya existía ese DNI
     * @throws SQLException si falla la base de datos
     */
    public boolean registrarPropietario(String dni, String nombre, String apellidos, String telefono)
            throws SQLException {
        try (Connection conn = conexion.getConexion()) {
            if (buscarIdPropietario(conn, dni) != null) {
                return false; // DNI repetido
            }
            try (PreparedStatement ps = conn.prepareStatement(SentenciasSQL.INSERTAR_PROPIETARIO)) {
                ps.setString(1, dni);
                ps.setString(2, nombre);
                ps.setString(3, apellidos);
                ps.setString(4, telefono);
                ps.executeUpdate();
            }
            return true;
        }
    }

    /** Devuelve el id del propietario con ese DNI, o null si no existe. */
    private Integer buscarIdPropietario(Connection conn, String dni) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SentenciasSQL.BUSCAR_ID_PROPIETARIO)) {
            ps.setString(1, dni);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("id_propietario");
                }
                return null;
            }
        }
    }

    // ==================== OPCIÓN 4: INSERTAR COCHE ====================

    /**
     * Inserta un coche nuevo, sin propietario (es del concesionario).
     * @param coche coche a insertar
     * @return true si se ha insertado, false si ya existía esa matrícula
     * @throws SQLException si falla la base de datos
     */
    public boolean insertarCoche(Coche coche) throws SQLException {
        if (buscarCoche(coche.getMatricula()) != null) {
            return false; // matrícula repetida
        }
        try (Connection conn = conexion.getConexion();
             PreparedStatement ps = conn.prepareStatement(SentenciasSQL.INSERTAR_COCHE)) {
            rellenarInsertCoche(ps, coche);
            ps.executeUpdate();
            return true;
        }
    }

    /** Pone los datos del coche en los ? del INSERT. Lo usan insertar y la importación CSV. */
    private void rellenarInsertCoche(PreparedStatement ps, Coche coche) throws SQLException {
        ps.setString(1, coche.getMatricula());
        ps.setString(2, coche.getMarca());
        ps.setString(3, coche.getModelo());
        ps.setString(4, coche.getExtras());
        ps.setDouble(5, coche.getPrecio());
    }

    /**
     * Busca un coche por matrícula.
     * @param matricula matrícula del coche
     * @return el coche, o null si no existe
     * @throws SQLException si falla la base de datos
     */
    public Coche buscarCoche(String matricula) throws SQLException {
        try (Connection conn = conexion.getConexion();
             PreparedStatement ps = conn.prepareStatement(SentenciasSQL.BUSCAR_COCHE)) {
            ps.setString(1, matricula);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return cocheDesdeFila(rs);
                }
                return null;
            }
        }
    }

    // ==================== OPCIÓN 5: IMPORTAR CSV ====================

    /**
     * Importa los coches de un CSV de forma transaccional: o entran todos o ninguno.
     * @param ruta ruta del fichero CSV
     * @return número de coches importados
     * @throws IOException si no se puede leer el fichero o una línea está mal
     * @throws NumberFormatException si un precio no es un número
     * @throws SQLException si falla algún INSERT (por ejemplo, una matrícula repetida); se deshace todo
     */
    public int importarCsv(String ruta) throws IOException, SQLException {
        // 1. Leer el fichero entero antes de tocar la base de datos
        List<Coche> coches = leerCsv(ruta);

        // 2. Insertarlos todos en una única transacción
        try (Connection conn = conexion.getConexion()) {
            conn.setAutoCommit(false); // a partir de aquí nada se guarda hasta el commit
            try (PreparedStatement ps = conn.prepareStatement(SentenciasSQL.INSERTAR_COCHE)) {
                for (Coche coche : coches) {
                    rellenarInsertCoche(ps, coche);
                    ps.executeUpdate();
                }
                conn.commit();   // todo ha ido bien: se guardan todos
            } catch (SQLException e) {
                conn.rollback(); // algo ha fallado: no se guarda ninguno
                throw e;
            }
        }
        return coches.size();
    }

    /** Lee el CSV (matricula;marca;modelo;extras;precio) y lo convierte en una lista de coches. */
    private List<Coche> leerCsv(String ruta) throws IOException {
        List<Coche> coches = new ArrayList<>();
        try (BufferedReader lector = new BufferedReader(new FileReader(ruta, StandardCharsets.UTF_8))) {
            lector.readLine(); // la primera línea es la cabecera: se salta
            String linea;
            int numLinea = 1;
            while ((linea = lector.readLine()) != null) {
                numLinea++;
                if (linea.isBlank()) {
                    continue; // línea vacía al final del fichero
                }
                String[] partes = linea.split(";", -1);
                if (partes.length != 5) {
                    throw new IOException("La línea " + numLinea + " del CSV no tiene 5 columnas");
                }
                // Double.parseDouble lanza NumberFormatException si el precio no es un número
                double precio = Double.parseDouble(partes[4].trim());
                coches.add(new Coche(normalizar(partes[0]), partes[1].trim(), partes[2].trim(),
                        textoONull(partes[3]), precio));
            }
        }
        return coches;
    }

    /** Quita espacios y devuelve null si queda vacío (por ejemplo, un coche sin extras). */
    private String textoONull(String texto) {
        String limpio = texto.trim();
        return limpio.isEmpty() ? null : limpio;
    }

    // ==================== OPCIONES 6 Y 7: LISTAR ====================

    /**
     * @return los coches que NO tienen propietario (son del concesionario)
     * @throws SQLException si falla la consulta
     */
    public List<Coche> listarCochesConcesionario() throws SQLException {
        return consultarCoches(SentenciasSQL.LISTAR_COCHES_CONCESIONARIO, false);
    }

    /**
     * @return los coches que SÍ tienen propietario, con su DNI
     * @throws SQLException si falla la consulta
     */
    public List<Coche> listarCochesPropietarios() throws SQLException {
        return consultarCoches(SentenciasSQL.LISTAR_COCHES_PROPIETARIOS, true);
    }

    /** Ejecuta un SELECT de coches y convierte cada fila en un objeto Coche. */
    private List<Coche> consultarCoches(String sql, boolean conDni) throws SQLException {
        List<Coche> coches = new ArrayList<>();
        try (Connection conn = conexion.getConexion();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Coche coche = cocheDesdeFila(rs);
                if (conDni) {
                    coche.setDniPropietario(rs.getString("dni"));
                }
                coches.add(coche);
            }
        }
        return coches;
    }

    /** Crea un Coche con los datos de la fila actual del ResultSet (mapeo a objeto). */
    private Coche cocheDesdeFila(ResultSet rs) throws SQLException {
        return new Coche(rs.getString("matricula"), rs.getString("marca"), rs.getString("modelo"),
                rs.getString("extras"), rs.getDouble("precio"));
    }

    // ==================== OPCIONES 8 Y 9: MODIFICAR Y BORRAR ====================

    /**
     * Modifica marca, modelo, extras y precio. La matrícula no se cambia: solo se usa para buscarlo.
     * @param coche coche con la matrícula a buscar y los datos nuevos
     * @return true si se ha modificado, false si no existe esa matrícula
     * @throws SQLException si falla la base de datos
     */
    public boolean modificarCoche(Coche coche) throws SQLException {
        try (Connection conn = conexion.getConexion();
             PreparedStatement ps = conn.prepareStatement(SentenciasSQL.MODIFICAR_COCHE)) {
            ps.setString(1, coche.getMarca());
            ps.setString(2, coche.getModelo());
            ps.setString(3, coche.getExtras());
            ps.setDouble(4, coche.getPrecio());
            ps.setString(5, coche.getMatricula()); // el WHERE
            return ps.executeUpdate() > 0;         // executeUpdate devuelve las filas afectadas
        }
    }

    /**
     * Borra un coche.
     * @param matricula matrícula del coche
     * @return true si se ha borrado, false si no existe
     * @throws SQLException si falla, por ejemplo si el coche tiene traspasos (clave foránea)
     */
    public boolean borrarCoche(String matricula) throws SQLException {
        try (Connection conn = conexion.getConexion();
             PreparedStatement ps = conn.prepareStatement(SentenciasSQL.BORRAR_COCHE)) {
            ps.setString(1, matricula);
            return ps.executeUpdate() > 0;
        }
    }

    // ==================== OPCIÓN 10: TRASPASO ====================

    /**
     * Vende un coche a un propietario de forma transaccional:
     * registra el traspaso y cambia el propietario del coche, o no hace ninguna de las dos cosas.
     * @param dniComprador DNI del comprador
     * @param matricula matrícula del coche
     * @param monto dinero de la operación
     * @throws IllegalArgumentException si no existe el comprador o el coche
     * @throws SQLException si falla la base de datos; se deshace todo
     */
    public void realizarTraspaso(String dniComprador, String matricula, double monto) throws SQLException {
        try (Connection conn = conexion.getConexion()) {
            // 1. Verificar que el comprador existe
            Integer idComprador = buscarIdPropietario(conn, dniComprador);
            if (idComprador == null) {
                throw new IllegalArgumentException("No existe ningún propietario con DNI " + dniComprador);
            }

            // 2. Verificar que el coche existe y averiguar su dueño actual (el vendedor)
            Integer idVendedor;
            try (PreparedStatement ps = conn.prepareStatement(SentenciasSQL.BUSCAR_COCHE)) {
                ps.setString(1, matricula);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw new IllegalArgumentException("No existe ningún coche con matrícula " + matricula);
                    }
                    int id = rs.getInt("id_propietario");
                    // getInt devuelve 0 si la columna es NULL; wasNull dice si lo era
                    idVendedor = rs.wasNull() ? null : id; // null = lo vende el concesionario
                }
            }

            // 3 Transacción insertar el traspaso y cambiar el propietario
            conn.setAutoCommit(false);
            try (PreparedStatement psTraspaso = conn.prepareStatement(SentenciasSQL.INSERTAR_TRASPASO);
                 PreparedStatement psCoche = conn.prepareStatement(SentenciasSQL.CAMBIAR_PROPIETARIO)) {
                psTraspaso.setString(1, matricula);
                if (idVendedor == null) {
                    psTraspaso.setNull(2, Types.INTEGER);
                } else {
                    psTraspaso.setInt(2, idVendedor);
                }
                psTraspaso.setInt(3, idComprador);
                psTraspaso.setDouble(4, monto);
                psTraspaso.executeUpdate();

                psCoche.setInt(1, idComprador);
                psCoche.setString(2, matricula);
                psCoche.executeUpdate();

                conn.commit();   // las dos operaciones han ido bien
            } catch (SQLException e) {
                conn.rollback(); // falla una: se deshacen las dos
                throw e;
            }
        }
    }

    // ==================== OPCIÓN 11: PROCEDIMIENTO ALMACENADO ====================

    /**
     * Llama al procedimiento almacenado sp_coches_por_marca (solo existe en MySQL).
     * @param marca marca a buscar
     * @return los coches de esa marca
     * @throws SQLException si falla la llamada
     */
    public List<Coche> cochesPorMarca(String marca) throws SQLException {
        List<Coche> coches = new ArrayList<>();
        try (Connection conn = conexion.getConexion();
             CallableStatement cs = conn.prepareCall(SentenciasSQL.LLAMAR_PROCEDIMIENTO)) {
            cs.setString(1, marca); // parámetro de entrada (IN)
            try (ResultSet rs = cs.executeQuery()) {
                while (rs.next()) {
                    Coche coche = cocheDesdeFila(rs);
                    coche.setDniPropietario(rs.getString("dni"));
                    coches.add(coche);
                }
            }
        }
        return coches;
    }

    // ==================== OPCIÓN 12: INFORME ====================

    /**
     * Genera el informe: total de coches, coches agrupados por marca y extra más repetido.
     * @param ruta ruta del fichero del informe
     * @throws IOException si no se puede escribir el fichero
     * @throws SQLException si falla alguna consulta
     */
    public void generarInforme(String ruta) throws IOException, SQLException {
        // primero las consultas, después se escribe el fichero
        int total = contarCoches();
        List<Coche> coches = consultarCoches(SentenciasSQL.LISTAR_COCHES_POR_MARCA, true);
        String extra = extraMasRepetido();

        try (PrintWriter escritor = new PrintWriter(new FileWriter(ruta, StandardCharsets.UTF_8))) {
            escritor.println("===== INFORME DEL CONCESIONARIO =====");
            escritor.println();
            escritor.println("Número total de coches: " + total);
            escritor.println();

            // los coches vienen ordenados por marca: cuando cambia la marca, escribo su título
            escritor.println("--- Coches agrupados por marca ---");
            String marcaAnterior = "";
            for (Coche coche : coches) {
                if (!coche.getMarca().equalsIgnoreCase(marcaAnterior)) {
                    escritor.println(coche.getMarca() + ":");
                    marcaAnterior = coche.getMarca();
                }
                escritor.println("   - " + coche);
            }
            escritor.println();
            escritor.println("Extra más repetido: " + extra);
        }
    }

    /** Cuenta los coches con COUNT(*). */
    private int contarCoches() throws SQLException {
        try (Connection conn = conexion.getConexion();
             PreparedStatement ps = conn.prepareStatement(SentenciasSQL.CONTAR_COCHES);
             ResultSet rs = ps.executeQuery()) {
            rs.next();          // COUNT(*) siempre devuelve una fila
            return rs.getInt(1); // primera columna
        }
    }

    /**
     * Busca el extra que más se repite. Los extras están en una sola columna separados por |,
     * así que se cuentan en Java con un mapa (extra → veces).
     */
    private String extraMasRepetido() throws SQLException {
        Map<String, Integer> contador = new HashMap<>();
        try (Connection conn = conexion.getConexion();
             PreparedStatement ps = conn.prepareStatement(SentenciasSQL.LISTAR_EXTRAS);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                for (String extra : rs.getString("extras").split("\\|")) {
                    if (!extra.isBlank()) {
                        String limpio = extra.trim();
                        contador.put(limpio, contador.getOrDefault(limpio, 0) + 1);
                    }
                }
            }
        }
        if (contador.isEmpty()) {
            return "Ningún coche tiene extras";
        }

        // buscar el número máximo de veces
        int max = 0;
        for (int veces : contador.values()) {
            if (veces > max) {
                max = veces;
            }
        }
        // juntar todos los extras que llegan a ese máximo (por si hay empate)
        List<String> masRepetidos = new ArrayList<>();
        for (String extra : contador.keySet()) {
            if (contador.get(extra) == max) {
                masRepetidos.add(extra);
            }
        }
        return String.join(", ", masRepetidos) + " (" + max + " veces)";
    }
}
