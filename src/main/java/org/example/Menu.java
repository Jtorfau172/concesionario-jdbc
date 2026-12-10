package org.example;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Scanner;

/**
 * Menú de texto: muestra las opciones, pide los datos y llama a GestorBD.
 */
public class Menu {

    private final Configuracion config;
    private final ConexionBD conexion;
    private final GestorBD gestor;
    private final Scanner teclado = new Scanner(System.in);

    /**
     * Crea el menú.
     * @param config configuración con las rutas de los ficheros
     * @param conexion gestor de conexiones
     * @param gestor operaciones con la base de datos
     */
    public Menu(Configuracion config, ConexionBD conexion, GestorBD gestor) {
        this.config = config;
        this.conexion = conexion;
        this.gestor = gestor;
    }

    /**
     * Pregunta qué base de datos usar y muestra el menú en bucle hasta que se elige salir.
     * Todas las excepciones de las opciones se capturan aquí, así el programa sigue funcionando.
     */
    public void iniciar() {
        int opcion = 1; // al arrancar se hace la opción 1: elegir la base de datos
        do {
            try {
                ejecutar(opcion);
            } catch (FileNotFoundException e) {
                System.out.println("No se encuentra el fichero: " + e.getMessage());
            } catch (IOException e) {
                System.out.println("Error de lectura o escritura: " + e.getMessage());
            } catch (NumberFormatException e) {
                System.out.println("Hay un número mal escrito: " + e.getMessage());
            } catch (IllegalArgumentException e) {
                System.out.println(e.getMessage());
            } catch (ClassNotFoundException e) {
                System.out.println("No se encuentra el driver JDBC: " + e.getMessage());
            } catch (SQLException e) {
                System.out.println("Error de base de datos: " + e.getMessage());
            }
            mostrarOpciones();
            opcion = pedirNumero("Elige una opción: ");
        } while (opcion != 0);
        System.out.println("Hasta luego");
    }

    /** Muestra las opciones del menú. */
    private void mostrarOpciones() {
        System.out.println("""

                ===== CONCESIONARIO (BBDD) =====
                1. Conectar BBDD
                2. Inicializar / crear tablas
                3. Registrar propietario
                4. Insertar coche
                5. Importar coches (CSV)
                6. Listar coches del concesionario
                7. Listar coches con propietario
                8. Modificar coche
                9. Borrar coche
                10. Realizar traspaso
                11. Ejecutar procedimiento almacenado (solo MySQL)
                12. Generar informe resumen
                0. Salir""");
    }

    /** Llama al método de cada opción. Las excepciones suben hasta iniciar(). */
    private void ejecutar(int opcion) throws IOException, SQLException, ClassNotFoundException {
        switch (opcion) {
            case 1 -> conectarBD();
            case 2 -> crearTablas();
            case 3 -> registrarPropietario();
            case 4 -> insertarCoche();
            case 5 -> importarCsv();
            case 6 -> mostrarCoches(gestor.listarCochesConcesionario());
            case 7 -> mostrarCoches(gestor.listarCochesPropietarios());
            case 8 -> modificarCoche();
            case 9 -> borrarCoche();
            case 10 -> realizarTraspaso();
            case 11 -> ejecutarProcedimiento();
            case 12 -> generarInforme();
            case 0 -> { }
            default -> System.out.println("Opción no válida");
        }
    }

    /** Opción 1: elige SQLite o MySQL y prueba la conexión. */
    private void conectarBD() throws ClassNotFoundException, SQLException {
        int tipo;
        do {
            tipo = pedirNumero("¿Qué base de datos quieres usar? 1. SQLite  2. MySQL: ");
        } while (tipo != 1 && tipo != 2);
        conexion.conectar(tipo);
        System.out.println("Conectado a " + (tipo == 1 ? "SQLite" : "MySQL"));
    }

    /** Opción 2: crea las tablas (y el procedimiento en MySQL). */
    private void crearTablas() throws SQLException {
        gestor.crearTablas();
        System.out.println("Tablas creadas (o ya existían)");
    }

    /** Opción 3: pide los datos de un propietario y lo registra. */
    private void registrarPropietario() throws SQLException {
        String dni = GestorBD.normalizar(pedirTexto("DNI: "));
        String nombre = pedirTexto("Nombre: ");
        String apellidos = pedirTexto("Apellidos: ");
        String telefono = pedirTextoOpcional("Teléfono (Intro si no tiene): ");
        if (gestor.registrarPropietario(dni, nombre, apellidos, telefono)) {
            System.out.println("Propietario registrado");
        } else {
            System.out.println("Ya existe un propietario con el DNI " + dni);
        }
    }

    /** Opción 4: pide los datos de un coche y lo inserta sin propietario. */
    private void insertarCoche() throws SQLException {
        String matricula = GestorBD.normalizar(pedirTexto("Matrícula: "));
        // compruebo antes para no pedir el resto de datos si ya existe
        if (gestor.buscarCoche(matricula) != null) {
            System.out.println("Ya existe un coche con la matrícula " + matricula);
            return;
        }
        Coche coche = pedirDatosCoche(matricula);
        if (gestor.insertarCoche(coche)) {
            System.out.println("Coche insertado: " + coche);
        } else {
            System.out.println("Ya existe un coche con la matrícula " + matricula);
        }
    }

    /** Opción 5: importa el CSV de la configuración. */
    private void importarCsv() throws IOException, SQLException {
        String ruta = config.getValor(Configuracion.RUTA_CSV);
        try {
            int importados = gestor.importarCsv(ruta);
            System.out.println("Coches importados: " + importados);
        } catch (SQLException e) {

            System.out.println("No se ha importado ningún coche (se ha hecho rollback): " + e.getMessage());
        }
    }

    /** Opción 8: modifica todos los datos de un coche menos la matrícula. */
    private void modificarCoche() throws SQLException {
        String matricula = GestorBD.normalizar(pedirTexto("Matrícula del coche a modificar: "));
        Coche actual = gestor.buscarCoche(matricula);
        if (actual == null) {
            System.out.println("No existe ningún coche con la matrícula " + matricula);
            return;
        }
        System.out.println("Datos actuales: " + actual);
        Coche nuevo = pedirDatosCoche(matricula); // la matrícula no se pide: se mantiene
        if (gestor.modificarCoche(nuevo)) {
            System.out.println("Coche modificado: " + nuevo);
        }
    }

    /** Opción 9: borra un coche. */
    private void borrarCoche() {
        String matricula = GestorBD.normalizar(pedirTexto("Matrícula del coche a borrar: "));
        try {
            if (gestor.borrarCoche(matricula)) {
                System.out.println("Coche borrado");
            } else {
                System.out.println("No existe ningún coche con la matrícula " + matricula);
            }
        } catch (SQLException e) {
            // la clave foránea de traspasos impide borrar un coche que se ha vendido
            System.out.println("No se puede borrar el coche (puede que tenga traspasos registrados): "
                    + e.getMessage());
        }
    }

    /** Opción 10: pide comprador, coche y dinero, y hace el traspaso. */
    private void realizarTraspaso() throws SQLException {
        String dni = GestorBD.normalizar(pedirTexto("DNI del comprador: "));
        String matricula = GestorBD.normalizar(pedirTexto("Matrícula del coche: "));
        double monto = pedirDecimal("Monto económico: ");
        gestor.realizarTraspaso(dni, matricula, monto);
        System.out.println("Traspaso realizado: el coche " + matricula + " pasa a " + dni);
    }

    /** Opción 11: llama al procedimiento almacenado (solo en MySQL). */
    private void ejecutarProcedimiento() throws SQLException {
        if (!conexion.esMysql()) {
            System.out.println("El procedimiento almacenado solo existe en MySQL");
            return;
        }
        String marca = pedirTexto("Marca: ");
        mostrarCoches(gestor.cochesPorMarca(marca));
    }

    /** Opción 12: genera el informe en el fichero de la configuración. */
    private void generarInforme() throws IOException, SQLException {
        String ruta = config.getValor(Configuracion.RUTA_INFORME);
        gestor.generarInforme(ruta);
        System.out.println("Informe generado en: " + ruta);
    }

    // ---------- Métodos auxiliares ----------

    /** Pide marca, modelo, extras y precio. Lo usan insertar y modificar. */
    private Coche pedirDatosCoche(String matricula) {
        String marca = pedirTexto("Marca: ");
        String modelo = pedirTexto("Modelo: ");
        String extras = pedirTextoOpcional("Extras separados por | (Intro si no tiene): ");
        double precio = pedirDecimal("Precio: ");
        return new Coche(matricula, marca, modelo, extras, precio);
    }

    /** Muestra una lista de coches, o avisa si está vacía. */
    private void mostrarCoches(List<Coche> coches) {
        if (coches.isEmpty()) {
            System.out.println("No hay coches para mostrar");
        }
        for (Coche coche : coches) {
            System.out.println(coche);
        }
    }

    /** Pide un texto que no puede estar vacío. */
    private String pedirTexto(String mensaje) {
        String texto;
        do {
            System.out.print(mensaje);
            texto = teclado.nextLine().trim();
            if (texto.isEmpty()) {
                System.out.println("El campo no puede estar vacío");
            }
        } while (texto.isEmpty());
        return texto;
    }

    /** Pide un texto que puede quedar vacío; en ese caso devuelve null. */
    private String pedirTextoOpcional(String mensaje) {
        System.out.print(mensaje);
        String texto = teclado.nextLine().trim();
        return texto.isEmpty() ? null : texto;
    }

    /** Pide un número entero; repite si el usuario escribe otra cosa. */
    private int pedirNumero(String mensaje) {
        while (true) {
            System.out.print(mensaje);
            try {
                return Integer.parseInt(teclado.nextLine().trim());
            } catch (NumberFormatException e) {
                System.out.println("Tienes que escribir un número entero");
            }
        }
    }

    /** Pide un número con decimales (admite coma o punto); repite si no es válido. */
    private double pedirDecimal(String mensaje) {
        while (true) {
            System.out.print(mensaje);
            try {
                return Double.parseDouble(teclado.nextLine().trim().replace(",", "."));
            } catch (NumberFormatException e) {
                System.out.println("Tienes que escribir un número, por ejemplo 15999.99");
            }
        }
    }
}
