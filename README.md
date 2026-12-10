# Camera Rental System - Backend & MySQL Workbench Guide

This project includes a Java HTTP Backend connected to MySQL, serving a complete Camera & Equipment Rental web application.

---

## 1. Database Configuration (MySQL & MySQL Workbench)

### Connection Parameters
- **Host**: `localhost`
- **Port**: `3306`
- **Database Name**: `camera_rental`
- **Username**: `root` or `kjit123`
- **Password**: `kjit123`

### Database Setup Script
The complete database initialization script is saved at:
📁 **`c:\cam\database_setup.sql`**

### How to Open & Run in MySQL Workbench:
1. Open **MySQL Workbench 8.0 CE** on your computer.
2. Click on your local MySQL connection (e.g. `Local instance MySQL84` or `root`).
3. In the top menu, go to **File** > **Open SQL Script...** (or press `Ctrl + Shift + O`).
4. Select `c:\cam\database_setup.sql`.
5. Click the **Execute (⚡ Lightning Bolt)** icon on the toolbar to run the script.
6. In the left **Schemas** pane, right-click and choose **Refresh All**. You will see `camera_rental` with the tables:
   - `users`: User profiles, roles, and hashed credentials.
   - `cameras`: Equipment catalog with categories, pricing, images, and rental status.
   - `rentals`: Active and completed rental records with timestamps and foreign keys.
   - `bookings`: Customer booking orders with phone number, email ID, rental duration, total amount, and status.
   - `booking_items`: Individual equipment items linked to each booking order.

---

## 2. Java Backend

### Backend Code
- Entrypoint: **`c:\cam\src\main\java\com\camerarental\server\Main.java`**
- User model: **`src\main\java\com\camerarental\model\User.java`**
- User operations: **`src\main\java\com\camerarental\service\UserOperations.java`** and `JdbcUserOperations.java`
- Input validation exception: **`src\main\java\com\camerarental\exception\InvalidUserInputException.java`**
- Servlet authentication: **`src\main\java\com\camerarental\web\AuthServlet.java`** (`GET` displays forms; `POST` performs registration/login)
- Dashboard access filter: **`src\main\java\com\camerarental\web\AuthFilter.java`** (checks the servlet `HttpSession`)
- JSP dashboard: **`src\main\webapp\user-dashboard.jsp`**
- Dedicated cart page: **`src\main\webapp\cart.html`**
- Dependencies: `lib\mysql-connector-j.jar` (MySQL JDBC Driver)

### How to Run the Backend:
You can start the backend at any time in either of two ways:

#### Option A: Quick Double-Click (Recommended)
Double-click the batch file:
📁 **`c:\cam\start_server.bat`**

#### Option B: From Terminal / PowerShell
```powershell
cd c:\cam
javac -cp "lib/*" -d bin src/main/java/com/camerarental/server/Main.java
java -cp "bin;lib/*" com.camerarental.server.Main
```

When the server starts, you will see:
```text
==========================================
     CAMERA RENTAL SYSTEM BACKEND
==========================================
Connected to MySQL database: camera_rental
Default users checked.

MySQL connected successfully.
Server running at:
http://localhost:8080
```

The quick start script runs the standalone Java HTTP server and rental pages. To package the web application, run `mvn package -DskipTests`; Maven creates `target/cam.war`. Deploy that WAR to Tomcat 10.1+ running Java 17 with MySQL available, then open `http://localhost:8080/cam/` (the `/cam` context assumes the WAR is named `cam.war`). The WAR starts and stops the rental API with the application, proxies its camera and booking routes, and uses `HttpSession` for servlet login/logout and the protected JSP dashboard. Configure `CAM_DB_USER` and `CAM_DB_PASSWORD` in the Tomcat environment when your database credentials differ from the defaults.

For Tomcat deployment, copy `target\cam.war` into Tomcat's `webapps` folder and start Tomcat. Tomcat expands and deploys the WAR automatically. Open `http://localhost:8080/cam/`; use the sign-in page or the provided default accounts. Stop Tomcat to stop the deployed application and its embedded API.

---

## 3. Web Application & Login Accounts

Open your browser at:
🌐 **`http://localhost:8080`**

### Default Accounts

| Role | Username | Password | Accessible Portal |
| :--- | :--- | :--- | :--- |
| **Admin** | `admin` | `admin123` | Equipment management, add new cameras, toggle availability (`/admin.html`) |
| **User** | `john` | `password123` | Browse catalog, filter categories, reserve cameras (`/user.html`) |
| **New User** | *(Register)* | *(Your Password)* | Click **Create Account** on the portal |
