import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;

public class CarRentalServer {

    // ======== DB CONNECTION (Connector layer via JDBC) ========
    static final String DB_URL = "jdbc:sqlite:car_rental.db";

    static Connection getConn() throws SQLException {
        return DriverManager.getConnection(DB_URL);
    }

    static void initDb() throws SQLException {
        try (Connection c = getConn(); Statement st = c.createStatement()) {
            st.executeUpdate("CREATE TABLE IF NOT EXISTS cars (" +
                    "id INTEGER PRIMARY KEY, model TEXT, rate REAL, available INTEGER)");
            st.executeUpdate("CREATE TABLE IF NOT EXISTS rentals (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, carId INTEGER, customer TEXT, days INTEGER)");
            // seed if empty
            ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM cars");
            if (rs.next() && rs.getInt(1) == 0) {
                st.executeUpdate("INSERT INTO cars(id,model,rate,available) VALUES " +
                    "(1,'Maruti Swift',1200,1)," +
                    "(2,'Hyundai i20',1500,1)," +
                    "(3,'Honda City',2200,1)," +
                    "(4,'Tata Nexon',2000,1)," +
                    "(5,'Maruti Baleno',1400,1)," +
                    "(6,'Hyundai Creta',2600,1)," +
                    "(7,'Toyota Innova Crysta',3800,1)," +
                    "(8,'Maruti Alto 800',900,1)," +
                    "(9,'Toyota Fortuner',5200,1)," +
                    "(10,'Hyundai Verna',2300,1)," +
                    "(11,'Mahindra Thar',3500,1)," +
                    "(12,'Mahindra XUV700',3600,1)");
            }
        }
    }

    // ======== SIMPLE JSON HELPERS ========
    static String jsonEscape(String s) { return s.replace("\\","\\\\").replace("\"","\\\""); }

    static String carsToJson() throws SQLException {
        StringBuilder sb = new StringBuilder();
        sb.append("[");
        try (Connection c = getConn();
             PreparedStatement ps = c.prepareStatement("SELECT id,model,rate,available FROM cars ORDER BY id");
             ResultSet rs = ps.executeQuery()) {
            boolean first = true;
            while (rs.next()) {
                if (!first) sb.append(",");
                first = false;
                sb.append("{")
                  .append("\"id\":").append(rs.getInt("id")).append(",")
                  .append("\"model\":\"").append(jsonEscape(rs.getString("model"))).append("\",")
                  .append("\"rate\":").append(rs.getDouble("rate")).append(",")
                  .append("\"available\":").append(rs.getInt("available") == 1 ? "true" : "false")
                  .append("}");
            }
        }
        sb.append("]");
        return sb.toString();
    }

    // ======== HTTP UTIL ========
    static void sendText(HttpExchange ex, int status, String body, String contentType) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", contentType + "; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
    }
    static Map<String,String> queryToMap(String q){
        Map<String,String> m = new HashMap<>();
        if(q==null) return m;
        for(String p: q.split("&")){
            int i = p.indexOf('=');
            if(i>0){
                String k = URLDecoder.decode(p.substring(0,i), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(p.substring(i+1), StandardCharsets.UTF_8);
                m.put(k,v);
            }
        }
        return m;
    }

    // ======== /api/cars ========
    static class CarsHandler implements HttpHandler {
        public void handle(HttpExchange ex) throws IOException {
            try {
                if ("GET".equals(ex.getRequestMethod())) {
                    sendText(ex, 200, carsToJson(), "application/json");
                } else {
                    sendText(ex, 405, "Method Not Allowed", "text/plain");
                }
            } catch (Exception e) { sendText(ex, 500, e.toString(), "text/plain"); }
        }
    }

    // ======== /api/rent?carId=&name=&days= ========
    static class RentHandler implements HttpHandler {
        public void handle(HttpExchange ex) throws IOException {
            try (Connection c = getConn()) {
                Map<String,String> q = queryToMap(ex.getRequestURI().getQuery());
                int carId = Integer.parseInt(q.getOrDefault("carId","0"));
                String name = q.getOrDefault("name","");
                int days = Integer.parseInt(q.getOrDefault("days","1"));

                try (PreparedStatement chk = c.prepareStatement("SELECT available FROM cars WHERE id=?")) {
                    chk.setInt(1, carId);
                    ResultSet rs = chk.executeQuery();
                    if (!rs.next()) { sendText(ex, 404, "Car not found", "text/plain"); return; }
                    if (rs.getInt("available") == 0) { sendText(ex, 409, "Car already rented", "text/plain"); return; }
                }

                c.setAutoCommit(false);
                try (PreparedStatement ins = c.prepareStatement(
                        "INSERT INTO rentals(carId,customer,days) VALUES (?,?,?)");
                     PreparedStatement upd = c.prepareStatement(
                        "UPDATE cars SET available=0 WHERE id=?")) {
                    ins.setInt(1, carId);
                    ins.setString(2, name);
                    ins.setInt(3, days);
                    ins.executeUpdate();
                    upd.setInt(1, carId);
                    upd.executeUpdate();
                    c.commit();
                } catch (Exception e) { c.rollback(); throw e; }

                sendText(ex, 200, "{\"status\":\"rented\"}", "application/json");
            } catch (Exception e) { sendText(ex, 500, e.toString(), "text/plain"); }
        }
    }

    // ======== /api/return?carId= ========
    static class ReturnHandler implements HttpHandler {
        public void handle(HttpExchange ex) throws IOException {
            try (Connection c = getConn()) {
                Map<String,String> q = queryToMap(ex.getRequestURI().getQuery());
                int carId = Integer.parseInt(q.getOrDefault("carId","0"));

                c.setAutoCommit(false);
                try (PreparedStatement del = c.prepareStatement("DELETE FROM rentals WHERE carId=?");
                     PreparedStatement upd = c.prepareStatement("UPDATE cars SET available=1 WHERE id=?")) {
                    del.setInt(1, carId);
                    del.executeUpdate();
                    upd.setInt(1, carId);
                    upd.executeUpdate();
                    c.commit();
                } catch (Exception e) { c.rollback(); throw e; }

                sendText(ex, 200, "{\"status\":\"returned\"}", "application/json");
            } catch (Exception e) { sendText(ex, 500, e.toString(), "text/plain"); }
        }
    }

    // ======== Serve static files from ./public ========
    static class StaticHandler implements HttpHandler {
        final File root;
        StaticHandler(File root){ this.root = root; }
        public void handle(HttpExchange ex) throws IOException {
            String p = ex.getRequestURI().getPath();
            if ("/".equals(p)) p = "/index.html";
            File f = new File(root, p);
            if (!f.getCanonicalPath().startsWith(root.getCanonicalPath()) || !f.exists()) {
                sendText(ex, 404, "Not found", "text/plain"); return;
            }
            String ct = p.endsWith(".html")?"text/html":
                        p.endsWith(".js")?"text/javascript":
                        p.endsWith(".css")?"text/css":"application/octet-stream";
            byte[] data = java.nio.file.Files.readAllBytes(f.toPath());
            ex.getResponseHeaders().set("Content-Type", ct + "; charset=utf-8");
            ex.sendResponseHeaders(200, data.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(data); }
        }
    }

    public static void main(String[] args) throws Exception {
        initDb();
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        File pub = new File("public");
        server.createContext("/", new StaticHandler(pub));
        server.createContext("/api/cars", new CarsHandler());
        server.createContext("/api/rent", new RentHandler());
        server.createContext("/api/return", new ReturnHandler());
        server.setExecutor(null);
        System.out.println("Car Rental Server running at http://localhost:8080");
        server.start();
    }
}
