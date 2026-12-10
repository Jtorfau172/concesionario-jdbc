<div align="center">

# 🚗 Concesionario JDBC

**Gestión de un concesionario en consola que funciona con MySQL y con SQLite usando el mismo código Java.**

![Java](https://img.shields.io/badge/Java_23-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Maven](https://img.shields.io/badge/Maven-C71A36?style=for-the-badge&logo=apachemaven&logoColor=white)
![MySQL](https://img.shields.io/badge/MySQL_8-4479A1?style=for-the-badge&logo=mysql&logoColor=white)
![SQLite](https://img.shields.io/badge/SQLite-003B57?style=for-the-badge&logo=sqlite&logoColor=white)

</div>

---

## 📋 Descripción

La aplicación gestiona el stock de coches de un concesionario, sus propietarios y los traspasos (compraventas) entre ellos. Al arrancar eliges el motor de base de datos, **SQLite** (embebida) o **MySQL** (servidor), y el resto del programa funciona igual con los dos gracias a la API estándar **JDBC**.

Es una práctica de *Acceso a Datos* de 2º DAM.

## ✨ Funcionalidades

| # | Opción | Detalle técnico |
|---|---|---|
| 1 | Conectar BBDD | Elige SQLite o MySQL en tiempo de ejecución |
| 2 | Crear tablas | DDL distinto para cada motor (`AUTO_INCREMENT` frente a `AUTOINCREMENT`) |
| 3 | Registrar propietario | DNI único y control del duplicado |
| 4 | Insertar coche | `PreparedStatement` para evitar inyección SQL |
| 5 | Importar coches (CSV) | **Transacción**: o entran todos o ninguno (`rollback`) |
| 6-7 | Listar coches | Del concesionario o con su propietario (`JOIN`) |
| 8-9 | Modificar / borrar | Respeta las claves foráneas |
| 10 | Realizar traspaso | **Transacción** que inserta el traspaso y cambia el propietario |
| 11 | Procedimiento almacenado | `CallableStatement` → `sp_coches_por_marca` (solo MySQL) |
| 12 | Informe resumen | Genera un fichero de texto con los datos |

## 🗂️ Modelo de datos

```mermaid
erDiagram
    PROPIETARIOS ||--o{ COCHES : "es dueño de"
    COCHES ||--o{ TRASPASOS : "se vende en"
    PROPIETARIOS ||--o{ TRASPASOS : "compra / vende"

    PROPIETARIOS {
        int id_propietario PK
        varchar dni UK
        varchar nombre
        varchar apellidos
        varchar telefono
    }
    COCHES {
        varchar matricula PK
        varchar marca
        varchar modelo
        varchar extras
        decimal precio
        int id_propietario FK "NULL = del concesionario"
    }
    TRASPASOS {
        int id_traspaso PK
        varchar matricula_coche FK
        int id_vendedor FK "NULL = vende el concesionario"
        int id_comprador FK
        decimal monto_economico
    }
```

El script completo, con el procedimiento almacenado, está en [`schema_concesionario.sql`](schema_concesionario.sql).

## 🏗️ Estructura

```
src/main/java/org/example/
├── Main.java            → punto de entrada
├── Menu.java            → menú de consola y lectura de datos
├── GestorBD.java        → operaciones CRUD, transacciones e informe
├── ConexionBD.java      → abre la conexión a SQLite o MySQL
├── SentenciasSQL.java   → todas las sentencias SQL en un solo sitio
├── Configuracion.java   → lee config.properties
└── Coche.java           → clase del modelo
src/main/resources/config.properties → conexión y rutas de ficheros
datos/ejemplo_CSV.csv                → coches de ejemplo para importar
```

## ▶️ Cómo ejecutarlo

**Requisitos:** JDK 23 y Maven. MySQL 8 solo si quieres usar el modo servidor.

```bash
git clone https://github.com/Jtorfau172/concesionario-jdbc.git
cd concesionario-jdbc
mvn compile exec:java -Dexec.mainClass="org.example.Main"
```

> También se puede abrir directamente en IntelliJ IDEA y ejecutar `Main`.

1. Elige la opción **1** y escoge SQLite o MySQL.
2. Ejecuta la opción **2** para crear las tablas (en MySQL también se crea el procedimiento).
3. Con la opción **5** importas los coches de ejemplo.

Para MySQL, pon tu usuario y tu contraseña en `src/main/resources/config.properties`.

## 🧠 Lo que he aprendido

- **JDBC es portable:** las mismas clases (`Connection`, `PreparedStatement`, `ResultSet`) sirven para dos motores; solo cambian el driver y la URL.
- **Transacciones:** con `setAutoCommit(false)`, `commit` y `rollback` los datos nunca se quedan a medias.
- **Detalles de cada motor:** en SQLite las claves foráneas hay que activarlas con `PRAGMA foreign_keys = ON` y no hay procedimientos almacenados; MySQL 8 necesita `allowPublicKeyRetrieval`.
- **Valores NULL:** `getInt()` devuelve `0` cuando la columna es NULL, así que hay que comprobarlo con `wasNull()`.
- **Gestión de recursos:** con *try-with-resources* las conexiones y las sentencias se cierran solas.

---

<div align="center">

Hecho por **[José Alberto Toro](https://github.com/Jtorfau172)** · 2º DAM

</div>
