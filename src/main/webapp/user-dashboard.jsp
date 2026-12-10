<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page import="jakarta.servlet.http.HttpSession" %>
<%
    HttpSession userSession = request.getSession(false);
    if (userSession == null || userSession.getAttribute("username") == null) {
        response.sendRedirect(request.getContextPath() + "/api/login");
        return;
    }
    String name = String.valueOf(userSession.getAttribute("fullName"));
%>
<!doctype html>
<html lang="en">
<head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>User Dashboard</title></head>
<body>
  <main>
    <h1>Welcome, <%= name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;") %></h1>
    <p>You are signed in to the camera rental application.</p>
    <a href="user.html">Open the camera catalog</a>
  </main>
</body>
</html>
