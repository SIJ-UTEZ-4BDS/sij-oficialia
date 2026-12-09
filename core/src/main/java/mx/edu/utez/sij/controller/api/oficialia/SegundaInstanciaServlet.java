package mx.edu.utez.sij.controller.api.oficialia;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import mx.edu.utez.sij.core.util.JsonResponseUtil;
import mx.edu.utez.sij.dao.oficialia.SegundaInstanciaDAO;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

@WebServlet("/api/oficialia/segunda-instancia")
public class SegundaInstanciaServlet extends HttpServlet {
    private final SegundaInstanciaDAO dao = new SegundaInstanciaDAO();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        HttpSession sesion = req.getSession(false);
        if (sesion == null || sesion.getAttribute("idUsuario") == null) {
            JsonResponseUtil.sendMessage(resp,401,false,"Sesion no activa."); return;
        }
        String rol = String.valueOf(sesion.getAttribute("rol"));
        if (!"ADMIN_OFICIALIA".equals(rol) && !"OPERADOR_OFICIALIA".equals(rol)) {
            JsonResponseUtil.sendMessage(resp,403,false,"Acceso restringido a Oficialia."); return;
        }
        Object juzgado = sesion.getAttribute("id_juzgado");
        if (juzgado == null) juzgado = sesion.getAttribute("idJuzgado");
        int idJuzgado, idExpediente;
        try { idJuzgado = Integer.parseInt(String.valueOf(juzgado)); }
        catch (NumberFormatException e) { JsonResponseUtil.sendMessage(resp,403,false,"Juzgado no disponible."); return; }
        try { idExpediente = Integer.parseInt(req.getParameter("idExpediente")); }
        catch (NumberFormatException e) { JsonResponseUtil.sendMessage(resp,400,false,"Expediente invalido."); return; }
        if (idJuzgado<=0 || idExpediente<=0) { JsonResponseUtil.sendMessage(resp,400,false,"Identificador invalido."); return; }
        try {
            Map<String,Object> situacion = dao.consultarSituacion(idExpediente,idJuzgado);
            if (situacion == null) { JsonResponseUtil.sendMessage(resp,404,false,"Expediente no disponible en tu juzgado."); return; }
            JsonResponseUtil.sendJson(resp,200,Map.of("ok",true,"situacion",situacion));
        } catch (SQLException e) {
            getServletContext().log("Error al consultar segunda instancia",e);
            JsonResponseUtil.sendMessage(resp,500,false,"No se pudo consultar segunda instancia.");
        }
    }
}
