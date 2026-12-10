package com.camerarental.server;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public class Main {

    // ============================================================
    // SERVER CONFIGURATION
    // ============================================================

    private static final int PORT = 8080;

    // ============================================================
    // MYSQL CONFIGURATION
    // ============================================================

    private static final String DB_URL =
            "jdbc:mysql://localhost:3306/camera_rental" +
            "?useSSL=false" +
            "&serverTimezone=UTC" +
            "&allowPublicKeyRetrieval=true";

    private static final String DB_USER =
            System.getenv("CAM_DB_USER") != null
                    ? System.getenv("CAM_DB_USER")
                    : "kjit123";

    private static final String DB_PASSWORD =
            System.getenv("CAM_DB_PASSWORD") != null
                    ? System.getenv("CAM_DB_PASSWORD")
                    : "kjit123";


    // ============================================================
    // SESSION STORAGE
    // ============================================================

    private static final Map<String, Session> sessions =
            new ConcurrentHashMap<>();


    // ============================================================
    // MAIN
    // ============================================================

    public static void main(String[] args) throws Exception {
        startApi(PORT);
    }

    /** Starts the rental API, either standalone or on an ephemeral loopback port for a WAR. */
    public static HttpServer startApi(int port) throws Exception {

        System.out.println("==========================================");
        System.out.println("     CAMERA RENTAL SYSTEM BACKEND");
        System.out.println("==========================================");

        // Test MySQL connection
        testDatabaseConnection();

        // Create default users if they don't exist
        createDefaultUsers();

        // Create HTTP server
        HttpServer server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", port),
                0
        );

        // API routes
        server.createContext("/api/register", new RegisterHandler());
        server.createContext("/api/login", new LoginHandler());
        server.createContext("/api/logout", new LogoutHandler());
        server.createContext("/api/me", new MeHandler());

        server.createContext("/api/cameras", new CameraHandler());

        server.createContext("/api/rent", new RentHandler());
        server.createContext("/api/return", new ReturnHandler());
        server.createContext("/api/bookings", new BookingHandler());

        // Frontend
        server.createContext("/", new StaticFileHandler());

        server.setExecutor(null);

        System.out.println();
        System.out.println("MySQL connected successfully.");
        System.out.println("Server running at:");
        System.out.println("http://127.0.0.1:" + server.getAddress().getPort());
        System.out.println();

        server.start();
        return server;
    }

    /** Creates the API cookie session for a servlet-authenticated account. */
    public static String bindSession(int userId, String username, String fullName, String role) {
        String token = createSessionToken();
        sessions.put(token, new Session(userId, username, fullName, role));
        return token;
    }

    public static void invalidateSession(String token) {
        if (token != null && !token.isBlank()) sessions.remove(token);
    }


    // ============================================================
    // DATABASE CONNECTION
    // ============================================================

    private static Connection getConnection() throws SQLException {

        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            throw new SQLException("MySQL JDBC driver is not available", e);
        }

        return DriverManager.getConnection(
                DB_URL,
                DB_USER,
                DB_PASSWORD
        );
    }


    private static void testDatabaseConnection() throws SQLException {

        try (Connection connection = getConnection()) {

            System.out.println(
                    "Connected to MySQL database: camera_rental"
            );
        }
    }


    // ============================================================
    // DEFAULT USERS
    // ============================================================

    private static void createDefaultUsers() throws SQLException {

        createOrUpdateDefaultUser(
                "admin",
                "admin123",
                "System Administrator",
                "ADMIN"
        );

        createOrUpdateDefaultUser(
                "john",
                "password123",
                "John Doe",
                "USER"
        );

        System.out.println("Default users checked.");
    }


    private static void createOrUpdateDefaultUser(
            String username,
            String password,
            String fullName,
            String role
    ) throws SQLException {

        String checkSql =
                "SELECT id FROM users WHERE username = ?";

        try (Connection connection = getConnection();
             PreparedStatement check =
                     connection.prepareStatement(checkSql)) {

            check.setString(1, username);

            try (ResultSet rs = check.executeQuery()) {

                if (rs.next()) {

                    // Update password to known default
                    String salt = createSalt();
                    String hash = hashPassword(password, salt);

                    String updateSql =
                            "UPDATE users " +
                            "SET full_name = ?, " +
                            "password_hash = ?, " +
                            "salt = ?, " +
                            "role = ? " +
                            "WHERE username = ?";

                    try (PreparedStatement update =
                                 connection.prepareStatement(updateSql)) {

                        update.setString(1, fullName);
                        update.setString(2, hash);
                        update.setString(3, salt);
                        update.setString(4, role);
                        update.setString(5, username);

                        update.executeUpdate();
                    }

                } else {

                    String salt = createSalt();
                    String hash = hashPassword(password, salt);

                    String insertSql =
                            "INSERT INTO users " +
                            "(full_name, username, password_hash, salt, role) " +
                            "VALUES (?, ?, ?, ?, ?)";

                    try (PreparedStatement insert =
                                 connection.prepareStatement(insertSql)) {

                        insert.setString(1, fullName);
                        insert.setString(2, username);
                        insert.setString(3, hash);
                        insert.setString(4, salt);
                        insert.setString(5, role);

                        insert.executeUpdate();
                    }
                }
            }
        }
    }


    // ============================================================
    // SESSION CLASS
    // ============================================================

    static class Session {

        int userId;
        String username;
        String fullName;
        String role;

        Session(
                int userId,
                String username,
                String fullName,
                String role
        ) {
            this.userId = userId;
            this.username = username;
            this.fullName = fullName;
            this.role = role;
        }

        String toJson() {

            return "{"
                    + "\"username\":\"" + jsonEscape(username) + "\","
                    + "\"fullName\":\"" + jsonEscape(fullName) + "\","
                    + "\"role\":\"" + jsonEscape(role) + "\""
                    + "}";
        }
    }


    // ============================================================
    // REGISTER
    // POST /api/register
    // ============================================================

    static class RegisterHandler implements HttpHandler {

        @Override
        public void handle(HttpExchange exchange) throws IOException {

            if (!"POST".equalsIgnoreCase(
                    exchange.getRequestMethod())) {

                sendJsonResponse(
                        exchange,
                        405,
                        errorJson("Method not allowed.")
                );

                return;
            }

            try {

                Map<String, String> params =
                        parseFormData(exchange.getRequestBody());

                String username =
                        params.get("username");

                String password =
                        params.get("password");

                String fullName =
                        params.get("fullName");


                // Validation
                if (username == null ||
                        password == null ||
                        fullName == null) {

                    sendJsonResponse(
                            exchange,
                            400,
                            errorJson("All fields are required.")
                    );

                    return;
                }


                username = username.trim();
                fullName = fullName.trim();


                if (fullName.length() < 2) {

                    sendJsonResponse(
                            exchange,
                            400,
                            errorJson("Please enter your full name.")
                    );

                    return;
                }


                if (username.length() < 3 ||
                        !username.matches("[a-zA-Z0-9_]+")) {

                    sendJsonResponse(
                            exchange,
                            400,
                            errorJson(
                                    "Invalid username. Use letters, numbers, or underscores only."
                            )
                    );

                    return;
                }


                if (password.length() < 6) {

                    sendJsonResponse(
                            exchange,
                            400,
                            errorJson(
                                    "Password must be at least 6 characters."
                            )
                    );

                    return;
                }


                // Check existing username
                String checkSql =
                        "SELECT id FROM users WHERE username = ?";


                try (Connection connection = getConnection();
                     PreparedStatement check =
                             connection.prepareStatement(checkSql)) {

                    check.setString(
                            1,
                            username.toLowerCase(Locale.ROOT)
                    );

                    try (ResultSet rs =
                                 check.executeQuery()) {

                        if (rs.next()) {

                            sendJsonResponse(
                                    exchange,
                                    409,
                                    errorJson(
                                            "Username already exists."
                                    )
                            );

                            return;
                        }
                    }


                    // Create secure password
                    String salt = createSalt();

                    String passwordHash =
                            hashPassword(password, salt);


                    String insertSql =
                            "INSERT INTO users " +
                            "(full_name, username, password_hash, salt, role) " +
                            "VALUES (?, ?, ?, ?, 'USER')";


                    try (PreparedStatement insert =
                                 connection.prepareStatement(
                                         insertSql,
                                         Statement.RETURN_GENERATED_KEYS
                                 )) {

                        insert.setString(1, fullName);
                        insert.setString(
                                2,
                                username.toLowerCase(Locale.ROOT)
                        );
                        insert.setString(3, passwordHash);
                        insert.setString(4, salt);

                        insert.executeUpdate();


                        int userId = -1;

                        try (ResultSet keys =
                                     insert.getGeneratedKeys()) {

                            if (keys.next()) {
                                userId = keys.getInt(1);
                            }
                        }


                        String userJson =
                                "{"
                                        + "\"username\":\""
                                        + jsonEscape(username)
                                        + "\","
                                        + "\"fullName\":\""
                                        + jsonEscape(fullName)
                                        + "\","
                                        + "\"role\":\"USER\""
                                        + "}";


                        String response =
                                "{"
                                        + "\"status\":\"success\","
                                        + "\"message\":\"Registration successful.\","
                                        + "\"user\":" + userJson
                                        + "}";


                        sendJsonResponse(
                                exchange,
                                200,
                                response
                        );
                    }
                }

            } catch (SQLException e) {

                e.printStackTrace();

                sendJsonResponse(
                        exchange,
                        500,
                        errorJson(
                                "Database error while registering user."
                        )
                );
            }
        }
    }


    // ============================================================
    // LOGIN
    // POST /api/login
    // ============================================================

    static class LoginHandler implements HttpHandler {

        @Override
        public void handle(HttpExchange exchange)
                throws IOException {

            if (!"POST".equalsIgnoreCase(
                    exchange.getRequestMethod())) {

                sendJsonResponse(
                        exchange,
                        405,
                        errorJson("Method not allowed.")
                );

                return;
            }


            try {

                Map<String, String> params =
                        parseFormData(exchange.getRequestBody());

                String username =
                        params.get("username");

                String password =
                        params.get("password");

                String requestedRole =
                        params.get("role");


                if (username == null ||
                        password == null ||
                        requestedRole == null) {

                    sendJsonResponse(
                            exchange,
                            400,
                            errorJson("Username, password and role are required.")
                    );

                    return;
                }


                String sql =
                        "SELECT id, full_name, username, " +
                        "password_hash, salt, role " +
                        "FROM users " +
                        "WHERE username = ?";


                try (Connection connection = getConnection();
                     PreparedStatement statement =
                             connection.prepareStatement(sql)) {

                    statement.setString(
                            1,
                            username.trim().toLowerCase(Locale.ROOT)
                    );


                    try (ResultSet rs =
                                 statement.executeQuery()) {

                        if (!rs.next()) {

                            sendJsonResponse(
                                    exchange,
                                    401,
                                    errorJson(
                                            "Invalid username or password."
                                    )
                            );

                            return;
                        }


                        int userId =
                                rs.getInt("id");

                        String dbUsername =
                                rs.getString("username");

                        String fullName =
                                rs.getString("full_name");

                        String dbHash =
                                rs.getString("password_hash");

                        String salt =
                                rs.getString("salt");

                        String dbRole =
                                rs.getString("role");


                        String calculatedHash =
                                hashPassword(
                                        password,
                                        salt
                                );


                        boolean passwordCorrect =
                                MessageDigest.isEqual(
                                        Base64.getDecoder()
                                                .decode(dbHash),
                                        Base64.getDecoder()
                                                .decode(calculatedHash)
                                );


                        boolean roleCorrect =
                                dbRole.equalsIgnoreCase(
                                        requestedRole
                                );


                        if (!passwordCorrect ||
                                !roleCorrect) {

                            sendJsonResponse(
                                    exchange,
                                    401,
                                    errorJson(
                                            "Invalid username or password."
                                    )
                            );

                            return;
                        }


                        // Create session
                        String sessionToken =
                                createSessionToken();


                        Session session =
                                new Session(
                                        userId,
                                        dbUsername,
                                        fullName,
                                        dbRole
                                );


                        sessions.put(
                                sessionToken,
                                session
                        );


                        // Set browser cookie
                        exchange.getResponseHeaders()
                                .add(
                                        "Set-Cookie",
                                        "SESSION_ID="
                                                + sessionToken
                                                + "; Path=/; HttpOnly; SameSite=Lax"
                                );


                        String response =
                                "{"
                                        + "\"status\":\"success\","
                                        + "\"user\":"
                                        + session.toJson()
                                        + "}";


                        sendJsonResponse(
                                exchange,
                                200,
                                response
                        );
                    }
                }

            } catch (SQLException e) {

                e.printStackTrace();

                sendJsonResponse(
                        exchange,
                        500,
                        errorJson(
                                "Database error while logging in."
                        )
                );
            }
        }
    }


    // ============================================================
    // LOGOUT
    // POST /api/logout
    // ============================================================

    static class LogoutHandler implements HttpHandler {

        @Override
        public void handle(HttpExchange exchange)
                throws IOException {

            if (!"POST".equalsIgnoreCase(
                    exchange.getRequestMethod())) {

                sendJsonResponse(
                        exchange,
                        405,
                        errorJson("Method not allowed.")
                );

                return;
            }


            String token =
                    getSessionToken(exchange);


            if (token != null) {
                sessions.remove(token);
            }


            exchange.getResponseHeaders().add(
                    "Set-Cookie",
                    "SESSION_ID=deleted; Path=/; Max-Age=0; HttpOnly"
            );


            sendJsonResponse(
                    exchange,
                    200,
                    "{\"status\":\"success\"}"
            );
        }
    }


    // ============================================================
    // CURRENT USER
    // GET /api/me
    // ============================================================

    static class MeHandler implements HttpHandler {

        @Override
        public void handle(HttpExchange exchange)
                throws IOException {

            Session session =
                    getSession(exchange);


            if (session == null) {

                sendJsonResponse(
                        exchange,
                        401,
                        errorJson("Not logged in.")
                );

                return;
            }


            sendJsonResponse(
                    exchange,
                    200,
                    session.toJson()
            );
        }
    }


    // ============================================================
    // CAMERA HANDLER
    // GET    /api/cameras
    // POST   /api/cameras
    // PUT    /api/cameras
    // ============================================================

    static class CameraHandler implements HttpHandler {

        @Override
        public void handle(HttpExchange exchange)
                throws IOException {

            String method =
                    exchange.getRequestMethod();


            try {

                // ------------------------------------------------
                // GET CAMERAS
                // ------------------------------------------------

                if ("GET".equalsIgnoreCase(method)) {

                    getCameras(exchange);

                    return;
                }


                // ------------------------------------------------
                // POST / PUT REQUIRE ADMIN
                // ------------------------------------------------

                Session session =
                        getSession(exchange);


                if (session == null) {

                    sendJsonResponse(
                            exchange,
                            401,
                            errorJson(
                                    "Please log in first."
                            )
                    );

                    return;
                }


                if (!"ADMIN".equalsIgnoreCase(
                        session.role)) {

                    sendJsonResponse(
                            exchange,
                            403,
                            errorJson(
                                    "Administrator access required."
                            )
                    );

                    return;
                }


                // ------------------------------------------------
                // ADD CAMERA
                // ------------------------------------------------

                if ("POST".equalsIgnoreCase(method)) {

                    addCamera(exchange);

                    return;
                }


                // ------------------------------------------------
                // UPDATE CAMERA
                // ------------------------------------------------

                if ("PUT".equalsIgnoreCase(method)) {

                    updateCamera(exchange);

                    return;
                }


                sendJsonResponse(
                        exchange,
                        405,
                        errorJson("Method not allowed.")
                );


            } catch (SQLException e) {

                e.printStackTrace();

                sendJsonResponse(
                        exchange,
                        500,
                        errorJson(
                                "Database error."
                        )
                );

            } catch (NumberFormatException e) {

                sendJsonResponse(
                        exchange,
                        400,
                        errorJson(
                                "Invalid number."
                        )
                );
            }
        }
    }


    // ============================================================
    // GET CAMERAS
    // ============================================================

    private static void getCameras(
            HttpExchange exchange
    ) throws SQLException, IOException {


        String sql =
                "SELECT id, name, category, price, " +
                "image_url, is_rented " +
                "FROM cameras " +
                "ORDER BY id";


        StringBuilder json =
                new StringBuilder("[");


        try (Connection connection = getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql);
             ResultSet rs =
                     statement.executeQuery()) {


            boolean first = true;


            while (rs.next()) {

                if (!first) {
                    json.append(",");
                }

                first = false;


                json.append("{");

                json.append("\"id\":")
                        .append(rs.getInt("id"))
                        .append(",");

                json.append("\"name\":\"")
                        .append(
                                jsonEscape(
                                        rs.getString("name")
                                )
                        )
                        .append("\",");

                json.append("\"price\":")
                        .append(
                                rs.getBigDecimal("price")
                        )
                        .append(",");

                json.append("\"category\":\"")
                        .append(
                                jsonEscape(
                                        rs.getString("category")
                                )
                        )
                        .append("\",");

                json.append("\"imageUrl\":\"")
                        .append(
                                jsonEscape(
                                        Optional.ofNullable(
                                                rs.getString("image_url")
                                        ).orElse("")
                                )
                        )
                        .append("\",");

                json.append("\"isRented\":")
                        .append(
                                rs.getBoolean("is_rented")
                        );

                json.append("}");
            }
        }


        json.append("]");


        sendJsonResponse(
                exchange,
                200,
                json.toString()
        );
    }


    // ============================================================
    // ADD CAMERA
    // ============================================================

    private static void addCamera(
            HttpExchange exchange
    ) throws IOException, SQLException {


        Map<String, String> params =
                parseFormData(exchange.getRequestBody());


        String name =
                params.get("name");

        String category =
                params.getOrDefault(
                        "category",
                        "Cameras"
                );

        String imageUrl =
                params.getOrDefault(
                        "imageUrl",
                        ""
                );

        String priceString =
                params.getOrDefault(
                        "price",
                        "0"
                );

        boolean isRented =
                Boolean.parseBoolean(
                        params.getOrDefault(
                                "isRented",
                                "false"
                        )
                );


        if (name == null ||
                name.trim().isEmpty()) {

            sendJsonResponse(
                    exchange,
                    400,
                    errorJson(
                            "Camera name is required."
                    )
            );

            return;
        }


        double price =
                Double.parseDouble(priceString);


        if (price < 0) {

            sendJsonResponse(
                    exchange,
                    400,
                    errorJson(
                            "Price cannot be negative."
                    )
            );

            return;
        }


        String sql =
                "INSERT INTO cameras " +
                "(name, category, price, image_url, is_rented) " +
                "VALUES (?, ?, ?, ?, ?)";


        try (Connection connection = getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(
                             sql,
                             Statement.RETURN_GENERATED_KEYS
                     )) {


            statement.setString(
                    1,
                    name.trim()
            );

            statement.setString(
                    2,
                    category
            );

            statement.setDouble(
                    3,
                    price
            );

            statement.setString(
                    4,
                    imageUrl
            );

            statement.setBoolean(
                    5,
                    isRented
            );


            statement.executeUpdate();


            int id = -1;


            try (ResultSet keys =
                         statement.getGeneratedKeys()) {

                if (keys.next()) {
                    id = keys.getInt(1);
                }
            }


            sendJsonResponse(
                    exchange,
                    200,
                    "{"
                            + "\"status\":\"success\","
                            + "\"id\":" + id
                            + "}"
            );
        }
    }


    // ============================================================
    // UPDATE CAMERA
    // ============================================================

    private static void updateCamera(
            HttpExchange exchange
    ) throws IOException, SQLException {


        Map<String, String> params =
                parseFormData(exchange.getRequestBody());


        int id =
                Integer.parseInt(
                        params.getOrDefault(
                                "id",
                                "-1"
                        )
                );


        String name =
                params.get("name");

        String category =
                params.getOrDefault(
                        "category",
                        "Cameras"
                );

        String imageUrl =
                params.getOrDefault(
                        "imageUrl",
                        ""
                );

        double price =
                Double.parseDouble(
                        params.getOrDefault(
                                "price",
                                "0"
                        )
                );


        if (id <= 0) {

            sendJsonResponse(
                    exchange,
                    400,
                    errorJson(
                            "Invalid camera ID."
                    )
            );

            return;
        }


        if (name == null ||
                name.trim().isEmpty()) {

            sendJsonResponse(
                    exchange,
                    400,
                    errorJson(
                            "Camera name is required."
                    )
            );

            return;
        }


        if (price < 0) {

            sendJsonResponse(
                    exchange,
                    400,
                    errorJson(
                            "Price cannot be negative."
                    )
            );

            return;
        }


        String rentedParam =
                params.get("isRented");


        String sql;


        if (rentedParam != null) {

            sql =
                    "UPDATE cameras " +
                    "SET name = ?, " +
                    "category = ?, " +
                    "price = ?, " +
                    "image_url = ?, " +
                    "is_rented = ? " +
                    "WHERE id = ?";

        } else {

            sql =
                    "UPDATE cameras " +
                    "SET name = ?, " +
                    "category = ?, " +
                    "price = ?, " +
                    "image_url = ? " +
                    "WHERE id = ?";
        }


        try (Connection connection = getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {


            statement.setString(
                    1,
                    name.trim()
            );

            statement.setString(
                    2,
                    category
            );

            statement.setDouble(
                    3,
                    price
            );

            statement.setString(
                    4,
                    imageUrl
            );


            if (rentedParam != null) {

                statement.setBoolean(
                        5,
                        Boolean.parseBoolean(
                                rentedParam
                        )
                );

                statement.setInt(
                        6,
                        id
                );

            } else {

                statement.setInt(
                        5,
                        id
                );
            }


            int affected =
                    statement.executeUpdate();


            if (affected == 0) {

                sendJsonResponse(
                        exchange,
                        404,
                        errorJson(
                                "Camera not found."
                        )
                );

                return;
            }


            sendJsonResponse(
                    exchange,
                    200,
                    "{\"status\":\"success\"}"
            );
        }
    }


    // ============================================================
    // RENT CAMERA
    // POST /api/rent
    // ============================================================

    static class RentHandler implements HttpHandler {

        @Override
        public void handle(HttpExchange exchange)
                throws IOException {


            if (!"POST".equalsIgnoreCase(
                    exchange.getRequestMethod())) {

                sendJsonResponse(
                        exchange,
                        405,
                        errorJson(
                                "Method not allowed."
                        )
                );

                return;
            }


            Session session =
                    getSession(exchange);


            if (session == null) {

                sendJsonResponse(
                        exchange,
                        401,
                        errorJson(
                                "Please log in before renting equipment."
                        )
                );

                return;
            }


            try {

                Map<String, String> params =
                        parseFormData(
                                exchange.getRequestBody()
                        );


                int cameraId =
                        Integer.parseInt(
                                params.getOrDefault(
                                        "id",
                                        "-1"
                                )
                        );


                if (cameraId <= 0) {

                    sendJsonResponse(
                            exchange,
                            400,
                            errorJson(
                                    "Invalid camera ID."
                            )
                    );

                    return;
                }


                // ADMIN request
                //
                // Your current admin.html uses /api/rent
                // to synchronize availability.
                //
                // Therefore ADMIN is allowed to toggle
                // availability here.

                if ("ADMIN".equalsIgnoreCase(
                        session.role)) {

                    toggleCameraAvailability(
                            exchange,
                            cameraId
                    );

                    return;
                }


                // Normal USER rental
                rentCamera(
                        exchange,
                        session.userId,
                        cameraId
                );


            } catch (SQLException e) {

                e.printStackTrace();

                sendJsonResponse(
                        exchange,
                        500,
                        errorJson(
                                "Database error while renting camera."
                        )
                );

            } catch (NumberFormatException e) {

                sendJsonResponse(
                        exchange,
                        400,
                        errorJson(
                                "Invalid camera ID."
                        )
                );
            }
        }
    }


    // ============================================================
    // ACTUAL USER RENTAL
    // ============================================================

    private static void rentCamera(
            HttpExchange exchange,
            int userId,
            int cameraId
    ) throws SQLException, IOException {


        Connection connection =
                getConnection();


        try {

            connection.setAutoCommit(false);


            // Lock camera row
            String selectSql =
                    "SELECT is_rented " +
                    "FROM cameras " +
                    "WHERE id = ? " +
                    "FOR UPDATE";


            boolean isRented;


            try (PreparedStatement select =
                         connection.prepareStatement(
                                 selectSql
                         )) {


                select.setInt(
                        1,
                        cameraId
                );


                try (ResultSet rs =
                             select.executeQuery()) {


                    if (!rs.next()) {

                        connection.rollback();

                        sendJsonResponse(
                                exchange,
                                404,
                                errorJson(
                                        "Camera not found."
                                )
                        );

                        return;
                    }


                    isRented =
                            rs.getBoolean(
                                    "is_rented"
                            );
                }
            }


            if (isRented) {

                connection.rollback();

                sendJsonResponse(
                        exchange,
                        409,
                        errorJson(
                                "This camera is already rented."
                        )
                );

                return;
            }


            // Create rental
            String rentalSql =
                    "INSERT INTO rentals " +
                    "(user_id, camera_id) " +
                    "VALUES (?, ?)";


            try (PreparedStatement rental =
                         connection.prepareStatement(
                                 rentalSql
                         )) {


                rental.setInt(
                        1,
                        userId
                );

                rental.setInt(
                        2,
                        cameraId
                );

                rental.executeUpdate();
            }


            // Mark camera rented
            String updateSql =
                    "UPDATE cameras " +
                    "SET is_rented = TRUE " +
                    "WHERE id = ?";


            try (PreparedStatement update =
                         connection.prepareStatement(
                                 updateSql
                         )) {

                update.setInt(
                        1,
                        cameraId
                );

                update.executeUpdate();
            }


            connection.commit();


            sendJsonResponse(
                    exchange,
                    200,
                    "{"
                            + "\"status\":\"success\","
                            + "\"message\":\"Camera rented successfully.\""
                            + "}"
            );


        } catch (SQLException e) {

            try {
                connection.rollback();
            } catch (SQLException ignored) {
            }

            throw e;

        } finally {

            try {
                connection.setAutoCommit(true);
            } catch (SQLException ignored) {
            }

            connection.close();
        }
    }


    // ============================================================
    // ADMIN AVAILABILITY TOGGLE
    // ============================================================

    private static void toggleCameraAvailability(
            HttpExchange exchange,
            int cameraId
    ) throws SQLException, IOException {


        String sql =
                "UPDATE cameras " +
                "SET is_rented = NOT is_rented " +
                "WHERE id = ?";


        try (Connection connection = getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {


            statement.setInt(
                    1,
                    cameraId
            );


            int affected =
                    statement.executeUpdate();


            if (affected == 0) {

                sendJsonResponse(
                        exchange,
                        404,
                        errorJson(
                                "Camera not found."
                        )
                );

                return;
            }


            sendJsonResponse(
                    exchange,
                    200,
                    "{\"status\":\"success\"}"
            );
        }
    }


    // ============================================================
    // RETURN CAMERA
    // POST /api/return
    // ============================================================

    static class ReturnHandler implements HttpHandler {

        @Override
        public void handle(HttpExchange exchange)
                throws IOException {


            if (!"POST".equalsIgnoreCase(
                    exchange.getRequestMethod())) {

                sendJsonResponse(
                        exchange,
                        405,
                        errorJson(
                                "Method not allowed."
                        )
                );

                return;
            }


            Session session =
                    getSession(exchange);


            if (session == null) {

                sendJsonResponse(
                        exchange,
                        401,
                        errorJson(
                                "Please log in first."
                        )
                );

                return;
            }


            try {

                Map<String, String> params =
                        parseFormData(
                                exchange.getRequestBody()
                        );


                int cameraId =
                        Integer.parseInt(
                                params.getOrDefault(
                                        "id",
                                        "-1"
                                )
                        );


                String rentalSql;


                if ("ADMIN".equalsIgnoreCase(
                        session.role)) {

                    rentalSql =
                            "SELECT id " +
                            "FROM rentals " +
                            "WHERE camera_id = ? " +
                            "AND returned_at IS NULL " +
                            "ORDER BY rented_at DESC " +
                            "LIMIT 1";

                } else {

                    rentalSql =
                            "SELECT id " +
                            "FROM rentals " +
                            "WHERE camera_id = ? " +
                            "AND user_id = ? " +
                            "AND returned_at IS NULL " +
                            "ORDER BY rented_at DESC " +
                            "LIMIT 1";
                }


                try (Connection connection =
                             getConnection()) {


                    int rentalId = -1;


                    try (PreparedStatement statement =
                                 connection.prepareStatement(
                                         rentalSql
                                 )) {


                        statement.setInt(
                                1,
                                cameraId
                        );


                        if (!"ADMIN".equalsIgnoreCase(
                                session.role)) {

                            statement.setInt(
                                    2,
                                    session.userId
                            );
                        }


                        try (ResultSet rs =
                                     statement.executeQuery()) {

                            if (rs.next()) {

                                rentalId =
                                        rs.getInt(
                                                "id"
                                        );
                            }
                        }
                    }


                    if (rentalId == -1) {

                        sendJsonResponse(
                                exchange,
                                404,
                                errorJson(
                                        "No active rental found."
                                )
                        );

                        return;
                    }


                    // Close rental
                    String updateRental =
                            "UPDATE rentals " +
                            "SET returned_at = CURRENT_TIMESTAMP " +
                            "WHERE id = ?";


                    try (PreparedStatement statement =
                                 connection.prepareStatement(
                                         updateRental
                                 )) {


                        statement.setInt(
                                1,
                                rentalId
                        );

                        statement.executeUpdate();
                    }


                    // Make camera available
                    String updateCamera =
                            "UPDATE cameras " +
                            "SET is_rented = FALSE " +
                            "WHERE id = ?";


                    try (PreparedStatement statement =
                                 connection.prepareStatement(
                                         updateCamera
                                 )) {


                        statement.setInt(
                                1,
                                cameraId
                        );

                        statement.executeUpdate();
                    }


                    sendJsonResponse(
                            exchange,
                            200,
                            "{"
                                    + "\"status\":\"success\","
                                    + "\"message\":\"Camera returned successfully.\""
                                    + "}"
                    );
                }


            } catch (SQLException e) {

                e.printStackTrace();

                sendJsonResponse(
                        exchange,
                        500,
                        errorJson(
                                "Database error while returning camera."
                        )
                );

            } catch (NumberFormatException e) {

                sendJsonResponse(
                        exchange,
                        400,
                        errorJson(
                                "Invalid camera ID."
                        )
                );
            }
        }
    }


    // ============================================================
    // BOOKING HANDLER (CART CHECKOUT & ADMIN UPDATES)
    // ============================================================

    static class BookingHandler implements HttpHandler {

        @Override
        public void handle(HttpExchange exchange) throws IOException {

            String method = exchange.getRequestMethod();

            try {
                if ("GET".equalsIgnoreCase(method)) {
                    getBookings(exchange);
                    return;
                }

                if ("POST".equalsIgnoreCase(method)) {
                    createBooking(exchange);
                    return;
                }

                if ("PUT".equalsIgnoreCase(method)) {
                    updateBookingStatus(exchange);
                    return;
                }

                sendJsonResponse(
                        exchange,
                        405,
                        errorJson("Method not allowed.")
                );

            } catch (SQLException e) {
                e.printStackTrace();
                sendJsonResponse(
                        exchange,
                        500,
                        errorJson("Database error during booking operation: " + e.getMessage())
                );
            }
        }
    }

    private static void getBookings(HttpExchange exchange)
            throws SQLException, IOException {

        Session session = getSession(exchange);

        String sql;
        boolean filterByUser = false;
        int queryUserId = 0;

        if (session != null && !"ADMIN".equalsIgnoreCase(session.role)) {
            sql = "SELECT id, user_id, customer_name, phone, email, rental_days, "
                + "total_amount, status, notes, created_at "
                + "FROM bookings WHERE user_id = ? ORDER BY created_at DESC";
            filterByUser = true;
            queryUserId = session.userId;
        } else {
            sql = "SELECT id, user_id, customer_name, phone, email, rental_days, "
                + "total_amount, status, notes, created_at "
                + "FROM bookings ORDER BY created_at DESC";
        }

        StringBuilder json = new StringBuilder("[");

        try (Connection connection = getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            if (filterByUser) {
                statement.setInt(1, queryUserId);
            }

            try (ResultSet rs = statement.executeQuery()) {
                boolean firstBooking = true;

                while (rs.next()) {
                    if (!firstBooking) {
                        json.append(",");
                    }
                    firstBooking = false;

                    int bookingId = rs.getInt("id");

                    json.append("{")
                        .append("\"id\":").append(bookingId).append(",")
                        .append("\"userId\":").append(rs.getInt("user_id")).append(",")
                        .append("\"customerName\":\"").append(jsonEscape(rs.getString("customer_name"))).append("\",")
                        .append("\"phone\":\"").append(jsonEscape(rs.getString("phone"))).append("\",")
                        .append("\"email\":\"").append(jsonEscape(rs.getString("email"))).append("\",")
                        .append("\"rentalDays\":").append(rs.getInt("rental_days")).append(",")
                        .append("\"totalAmount\":").append(rs.getBigDecimal("total_amount")).append(",")
                        .append("\"status\":\"").append(jsonEscape(rs.getString("status"))).append("\",")
                        .append("\"notes\":\"").append(jsonEscape(rs.getString("notes"))).append("\",")
                        .append("\"createdAt\":\"").append(jsonEscape(rs.getString("created_at"))).append("\",")
                        .append("\"items\":[");

                    String itemsSql = "SELECT bi.camera_id, bi.daily_price, c.name, c.category, c.image_url "
                                    + "FROM booking_items bi "
                                    + "JOIN cameras c ON bi.camera_id = c.id "
                                    + "WHERE bi.booking_id = ?";

                    try (PreparedStatement itemStmt = connection.prepareStatement(itemsSql)) {
                        itemStmt.setInt(1, bookingId);
                        try (ResultSet itemRs = itemStmt.executeQuery()) {
                            boolean firstItem = true;
                            while (itemRs.next()) {
                                if (!firstItem) json.append(",");
                                firstItem = false;
                                json.append("{")
                                    .append("\"cameraId\":").append(itemRs.getInt("camera_id")).append(",")
                                    .append("\"name\":\"").append(jsonEscape(itemRs.getString("name"))).append("\",")
                                    .append("\"category\":\"").append(jsonEscape(itemRs.getString("category"))).append("\",")
                                    .append("\"imageUrl\":\"").append(jsonEscape(itemRs.getString("image_url"))).append("\",")
                                    .append("\"dailyPrice\":").append(itemRs.getBigDecimal("daily_price"))
                                    .append("}");
                            }
                        }
                    }

                    json.append("]}");
                }
            }
        }

        json.append("]");
        sendJsonResponse(exchange, 200, json.toString());
    }

    private static void createBooking(HttpExchange exchange)
            throws SQLException, IOException {

        Map<String, String> params = parseFormData(exchange.getRequestBody());

        String customerName = params.get("customerName");
        if (customerName == null || customerName.trim().isEmpty()) {
            customerName = params.get("name");
        }
        String phone = params.get("phone");
        String email = params.get("email");
        String daysStr = params.get("days");
        String cameraIdsStr = params.get("cameraIds");
        String notes = params.getOrDefault("notes", "");

        if (customerName == null || customerName.trim().isEmpty()) {
            sendJsonResponse(exchange, 400, errorJson("Full name is required."));
            return;
        }

        if (phone == null || phone.trim().length() < 7) {
            sendJsonResponse(exchange, 400, errorJson("Valid phone number is required."));
            return;
        }

        if (email == null || !email.contains("@")) {
            sendJsonResponse(exchange, 400, errorJson("Valid email address is required."));
            return;
        }

        if (cameraIdsStr == null || cameraIdsStr.trim().isEmpty()) {
            sendJsonResponse(exchange, 400, errorJson("Please add at least one camera item to your cart."));
            return;
        }

        int rentalDays = 1;
        if (daysStr != null && !daysStr.trim().isEmpty()) {
            try {
                rentalDays = Math.max(1, Integer.parseInt(daysStr.trim()));
            } catch (NumberFormatException ignored) {}
        }

        String[] idTokens = cameraIdsStr.split(",");
        List<Integer> cameraIds = new ArrayList<>();
        for (String token : idTokens) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                try {
                    int cid = Integer.parseInt(trimmed);
                    if (!cameraIds.contains(cid)) {
                        cameraIds.add(cid);
                    }
                } catch (NumberFormatException ignored) {}
            }
        }

        if (cameraIds.isEmpty()) {
            sendJsonResponse(exchange, 400, errorJson("Invalid camera item selections."));
            return;
        }

        Session session = getSession(exchange);
        Integer userId = (session != null) ? session.userId : null;

        Connection connection = getConnection();
        try {
            connection.setAutoCommit(false);

            List<Double> itemPrices = new ArrayList<>();
            double totalDailyPrice = 0.0;

            for (int cid : cameraIds) {
                String checkSql = "SELECT id, name, price, is_rented FROM cameras WHERE id = ? FOR UPDATE";
                try (PreparedStatement checkStmt = connection.prepareStatement(checkSql)) {
                    checkStmt.setInt(1, cid);
                    try (ResultSet rs = checkStmt.executeQuery()) {
                        if (!rs.next()) {
                            connection.rollback();
                            sendJsonResponse(exchange, 404, errorJson("Camera #" + cid + " not found."));
                            return;
                        }
                        boolean isRented = rs.getBoolean("is_rented");
                        String camName = rs.getString("name");
                        double price = rs.getDouble("price");

                        if (isRented) {
                            connection.rollback();
                            sendJsonResponse(exchange, 409, errorJson("'" + camName + "' is already rented or unavailable."));
                            return;
                        }

                        itemPrices.add(price);
                        totalDailyPrice += price;
                    }
                }
            }

            double totalAmount = totalDailyPrice * rentalDays;

            String bookingSql = "INSERT INTO bookings (user_id, customer_name, phone, email, rental_days, total_amount, status, notes) "
                              + "VALUES (?, ?, ?, ?, ?, ?, 'CONFIRMED', ?)";
            int newBookingId = -1;

            try (PreparedStatement bStmt = connection.prepareStatement(bookingSql, Statement.RETURN_GENERATED_KEYS)) {
                if (userId != null && userId > 0) {
                    bStmt.setInt(1, userId);
                } else {
                    bStmt.setNull(1, Types.INTEGER);
                }
                bStmt.setString(2, customerName.trim());
                bStmt.setString(3, phone.trim());
                bStmt.setString(4, email.trim().toLowerCase(Locale.ROOT));
                bStmt.setInt(5, rentalDays);
                bStmt.setDouble(6, totalAmount);
                bStmt.setString(7, notes.trim());

                bStmt.executeUpdate();

                try (ResultSet keys = bStmt.getGeneratedKeys()) {
                    if (keys.next()) {
                        newBookingId = keys.getInt(1);
                    }
                }
            }

            if (newBookingId == -1) {
                connection.rollback();
                sendJsonResponse(exchange, 500, errorJson("Failed to generate booking reference."));
                return;
            }

            String itemSql = "INSERT INTO booking_items (booking_id, camera_id, daily_price) VALUES (?, ?, ?)";
            String markCamSql = "UPDATE cameras SET is_rented = TRUE WHERE id = ?";
            String rentalRecordSql = "INSERT INTO rentals (user_id, camera_id) VALUES (?, ?)";

            for (int i = 0; i < cameraIds.size(); i++) {
                int cid = cameraIds.get(i);
                double dPrice = itemPrices.get(i);

                try (PreparedStatement itemStmt = connection.prepareStatement(itemSql)) {
                    itemStmt.setInt(1, newBookingId);
                    itemStmt.setInt(2, cid);
                    itemStmt.setDouble(3, dPrice);
                    itemStmt.executeUpdate();
                }

                try (PreparedStatement camStmt = connection.prepareStatement(markCamSql)) {
                    camStmt.setInt(1, cid);
                    camStmt.executeUpdate();
                }

                if (userId != null && userId > 0) {
                    try (PreparedStatement rStmt = connection.prepareStatement(rentalRecordSql)) {
                        rStmt.setInt(1, userId);
                        rStmt.setInt(2, cid);
                        rStmt.executeUpdate();
                    }
                }
            }

            connection.commit();

            String successJson = "{"
                    + "\"status\":\"success\","
                    + "\"message\":\"Booking confirmed successfully!\","
                    + "\"bookingId\":" + newBookingId + ","
                    + "\"totalAmount\":" + totalAmount + ","
                    + "\"itemCount\":" + cameraIds.size() + ","
                    + "\"customerName\":\"" + jsonEscape(customerName) + "\""
                    + "}";

            sendJsonResponse(exchange, 200, successJson);

        } catch (SQLException e) {
            try { connection.rollback(); } catch (SQLException ignored) {}
            throw e;
        } finally {
            try { connection.setAutoCommit(true); } catch (SQLException ignored) {}
            connection.close();
        }
    }

    private static void updateBookingStatus(HttpExchange exchange)
            throws SQLException, IOException {

        Session session = getSession(exchange);
        if (session == null || !"ADMIN".equalsIgnoreCase(session.role)) {
            sendJsonResponse(exchange, 403, errorJson("Administrator access required to update booking status."));
            return;
        }

        Map<String, String> params = parseFormData(exchange.getRequestBody());
        String idStr = params.get("id");
        String status = params.get("status");

        if (idStr == null || status == null) {
            sendJsonResponse(exchange, 400, errorJson("Booking ID and status are required."));
            return;
        }

        int bookingId;
        try {
            bookingId = Integer.parseInt(idStr);
        } catch (NumberFormatException e) {
            sendJsonResponse(exchange, 400, errorJson("Invalid booking ID."));
            return;
        }

        String normalizedStatus = status.trim().toUpperCase(Locale.ROOT);
        if (!Arrays.asList("CONFIRMED", "COLLECTED", "RETURNED", "CANCELLED").contains(normalizedStatus)) {
            sendJsonResponse(exchange, 400, errorJson("Invalid status value."));
            return;
        }

        try (Connection connection = getConnection()) {
            connection.setAutoCommit(false);

            try {
                if ("RETURNED".equals(normalizedStatus) || "CANCELLED".equals(normalizedStatus)) {
                    String releaseCamerasSql = "UPDATE cameras SET is_rented = FALSE "
                                             + "WHERE id IN (SELECT camera_id FROM booking_items WHERE booking_id = ?)";
                    try (PreparedStatement relStmt = connection.prepareStatement(releaseCamerasSql)) {
                        relStmt.setInt(1, bookingId);
                        relStmt.executeUpdate();
                    }

                    String closeRentalsSql = "UPDATE rentals SET returned_at = CURRENT_TIMESTAMP "
                                           + "WHERE camera_id IN (SELECT camera_id FROM booking_items WHERE booking_id = ?) "
                                           + "AND returned_at IS NULL";
                    try (PreparedStatement crStmt = connection.prepareStatement(closeRentalsSql)) {
                        crStmt.setInt(1, bookingId);
                        crStmt.executeUpdate();
                    }
                }

                String updateSql = "UPDATE bookings SET status = ? WHERE id = ?";
                try (PreparedStatement updateStmt = connection.prepareStatement(updateSql)) {
                    updateStmt.setString(1, normalizedStatus);
                    updateStmt.setInt(2, bookingId);
                    int rows = updateStmt.executeUpdate();
                    if (rows == 0) {
                        connection.rollback();
                        sendJsonResponse(exchange, 404, errorJson("Booking not found."));
                        return;
                    }
                }

                connection.commit();

                sendJsonResponse(exchange, 200, "{\"status\":\"success\",\"message\":\"Booking status updated to " + normalizedStatus + ".\"}");

            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }


    // ============================================================
    // STATIC FRONTEND SERVER
    // ============================================================

    static class StaticFileHandler implements HttpHandler {

        @Override
        public void handle(HttpExchange exchange)
                throws IOException {


            String requestPath =
                    exchange.getRequestURI().getPath();


            if (requestPath.equals("/")) {
                requestPath = "/index.html";
            }


            // Security: prevent ../ path traversal
            if (requestPath.contains("..")) {

                exchange.sendResponseHeaders(
                        403,
                        -1
                );

                return;
            }


            Path publicDirectory =
                    Paths.get("public")
                            .toAbsolutePath()
                            .normalize();


            Path requestedFile =
                    publicDirectory
                            .resolve(
                                    requestPath.substring(1)
                            )
                            .normalize();


            if (!requestedFile.startsWith(
                    publicDirectory
            )) {

                exchange.sendResponseHeaders(
                        403,
                        -1
                );

                return;
            }


            if (!Files.exists(requestedFile) ||
                    Files.isDirectory(requestedFile)) {

                exchange.sendResponseHeaders(
                        404,
                        -1
                );

                return;
            }


            byte[] bytes =
                    Files.readAllBytes(
                            requestedFile
                    );


            String contentType =
                    getContentType(
                            requestedFile.toString()
                    );


            exchange.getResponseHeaders()
                    .set(
                            "Content-Type",
                            contentType
                    );


            exchange.sendResponseHeaders(
                    200,
                    bytes.length
            );


            try (OutputStream output =
                         exchange.getResponseBody()) {

                output.write(bytes);
            }
        }
    }


    // ============================================================
    // CONTENT TYPE
    // ============================================================

    private static String getContentType(
            String fileName
    ) {

        String lower =
                fileName.toLowerCase(
                        Locale.ROOT
                );


        if (lower.endsWith(".html")) {
            return "text/html; charset=UTF-8";
        }

        if (lower.endsWith(".css")) {
            return "text/css; charset=UTF-8";
        }

        if (lower.endsWith(".js")) {
            return "application/javascript; charset=UTF-8";
        }

        if (lower.endsWith(".json")) {
            return "application/json; charset=UTF-8";
        }

        if (lower.endsWith(".png")) {
            return "image/png";
        }

        if (lower.endsWith(".jpg") ||
                lower.endsWith(".jpeg")) {

            return "image/jpeg";
        }

        if (lower.endsWith(".webp")) {
            return "image/webp";
        }

        if (lower.endsWith(".svg")) {
            return "image/svg+xml";
        }

        if (lower.endsWith(".ico")) {
            return "image/x-icon";
        }


        return "application/octet-stream";
    }


    // ============================================================
    // SESSION FUNCTIONS
    // ============================================================

    private static String createSessionToken() {

        byte[] bytes =
                new byte[32];

        new SecureRandom()
                .nextBytes(bytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes);
    }


    private static String getSessionToken(
            HttpExchange exchange
    ) {

        Headers headers =
                exchange.getRequestHeaders();


        String cookieHeader =
                headers.getFirst("Cookie");


        if (cookieHeader == null) {
            return null;
        }


        String[] cookies =
                cookieHeader.split(";");


        for (String cookie : cookies) {

            String trimmed =
                    cookie.trim();


            if (trimmed.startsWith(
                    "SESSION_ID="
            )) {

                return trimmed.substring(
                        "SESSION_ID=".length()
                );
            }
        }


        return null;
    }


    private static Session getSession(
            HttpExchange exchange
    ) {

        String token =
                getSessionToken(exchange);


        if (token == null) {
            return null;
        }


        return sessions.get(token);
    }


    // ============================================================
    // FORM DATA PARSER
    // ============================================================

    private static Map<String, String> parseFormData(
            InputStream input
    ) throws IOException {


        BufferedReader reader =
                new BufferedReader(
                        new InputStreamReader(
                                input,
                                StandardCharsets.UTF_8
                        )
                );


        StringBuilder body =
                new StringBuilder();


        String line;


        while ((line = reader.readLine()) != null) {

            body.append(line);
        }


        Map<String, String> result =
                new HashMap<>();


        if (body.length() == 0) {
            return result;
        }


        String[] pairs =
                body.toString().split("&");


        for (String pair : pairs) {

            String[] keyValue =
                    pair.split("=", 2);


            String key =
                    URLDecoder.decode(
                            keyValue[0],
                            StandardCharsets.UTF_8
                    );


            String value =
                    keyValue.length > 1
                            ? URLDecoder.decode(
                                    keyValue[1],
                                    StandardCharsets.UTF_8
                            )
                            : "";


            result.put(
                    key,
                    value
            );
        }


        return result;
    }


    // ============================================================
    // PASSWORD HASHING
    // ============================================================

    private static String createSalt() {

        byte[] salt =
                new byte[16];


        new SecureRandom()
                .nextBytes(salt);


        return Base64.getEncoder()
                .encodeToString(salt);
    }


    private static String hashPassword(
            String password,
            String salt
    ) {

        PBEKeySpec spec =
                new PBEKeySpec(
                        password.toCharArray(),
                        Base64.getDecoder()
                                .decode(salt),
                        120000,
                        256
                );


        try {

            byte[] hash =
                    SecretKeyFactory
                            .getInstance(
                                    "PBKDF2WithHmacSHA256"
                            )
                            .generateSecret(spec)
                            .getEncoded();


            return Base64.getEncoder()
                    .encodeToString(hash);


        } catch (GeneralSecurityException e) {

            throw new IllegalStateException(
                    "Unable to hash password.",
                    e
            );

        } finally {

            spec.clearPassword();
        }
    }


    // ============================================================
    // JSON ESCAPE
    // ============================================================

    private static String jsonEscape(
            String value
    ) {

        if (value == null) {
            return "";
        }


        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }


    // ============================================================
    // JSON ERROR
    // ============================================================

    private static String errorJson(
            String message
    ) {

        return "{"
                + "\"status\":\"error\","
                + "\"message\":\""
                + jsonEscape(message)
                + "\""
                + "}";
    }


    // ============================================================
    // SEND JSON
    // ============================================================

    private static void sendJsonResponse(
            HttpExchange exchange,
            int statusCode,
            String response
    ) throws IOException {


        byte[] bytes =
                response.getBytes(
                        StandardCharsets.UTF_8
                );


        exchange.getResponseHeaders()
                .set(
                        "Content-Type",
                        "application/json; charset=UTF-8"
                );


        exchange.getResponseHeaders()
                .set(
                        "Cache-Control",
                        "no-store"
                );


        exchange.sendResponseHeaders(
                statusCode,
                bytes.length
        );


        try (OutputStream output =
                     exchange.getResponseBody()) {

            output.write(bytes);
        }
    }
}
