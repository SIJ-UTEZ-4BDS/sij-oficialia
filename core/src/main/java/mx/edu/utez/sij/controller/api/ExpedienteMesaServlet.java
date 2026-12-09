
package mx.edu.utez.sij.controller.api;

import mx.edu.utez.sij.model.oficialia.RevisionDuplicidad;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import mx.edu.utez.sij.core.util.JsonResponseUtil;
import mx.edu.utez.sij.dao.oficialia.OficioMesaDAO;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@WebServlet("/api/expedientes")
public class ExpedienteMesaServlet extends HttpServlet {

    // =====================================================
    // VALIDAR ACCESO AL MODULO
    // =====================================================

    private boolean tieneAccesoOficialia(String rol) {

        return "SUPER_ADMIN".equals(rol)

                || "ADMIN_OFICIALIA".equals(rol)

                || "OPERADOR_OFICIALIA".equals(rol);
    }

    private boolean esAdministrador(String rol) {

        return "SUPER_ADMIN".equals(rol)

                || "ADMIN_OFICIALIA".equals(rol);
    }

    // =====================================================
    // OBTENER JUZGADO DE LA SESION
    // =====================================================

    private Integer obtenerIdJuzgado(
            HttpSession session,
            String rol
    ) {

        Object valor = session.getAttribute("idJuzgado");

        if (valor instanceof Number numero
                && numero.intValue() > 0) {

            return numero.intValue();
        }

        if (valor instanceof String texto) {

            try {

                int idJuzgado = Integer.parseInt(texto);

                if (idJuzgado > 0) {

                    return idJuzgado;
                }

            } catch (NumberFormatException ignored) {
            }
        }

        return null;
    }

    private Integer obtenerIdUsuario(
            HttpSession session
    ) {

        Object valor =
                session.getAttribute("idUsuario");

        if (valor instanceof Number numero
                && numero.intValue() > 0) {

            return numero.intValue();
        }

        if (valor instanceof String texto) {

            try {

                int idUsuario = Integer.parseInt(texto);

                if (idUsuario > 0) {

                    return idUsuario;
                }

            } catch (NumberFormatException ignored) {
            }
        }

        return null;
    }

    // =====================================================
    // CONSULTAR MATERIAS, MESAS Y EXPEDIENTES
    // =====================================================

    @Override
    protected void doGet(
            HttpServletRequest req,
            HttpServletResponse resp
    ) throws IOException {

        HttpSession session =
                req.getSession(false);

        if (session == null
                || obtenerIdUsuario(session) == null) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_UNAUTHORIZED,
                    false,
                    "Sesion no activa."
            );

            return;
        }

        String rol =
                (String) session.getAttribute("rol");

        if (!tieneAccesoOficialia(rol)) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_FORBIDDEN,
                    false,
                    "No tiene acceso al modulo de Oficialia."
            );

            return;
        }

        Integer idJuzgado =
                obtenerIdJuzgado(session, rol);

        if (idJuzgado == null) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_FORBIDDEN,
                    false,
                    "Su cuenta no tiene un juzgado asignado."
            );

            return;
        }

        String idMateriaParam =
                req.getParameter("idMateria");

        try {

            OficioMesaDAO dao =
                    new OficioMesaDAO();

            // =============================================
            // CONSULTAR MESAS POR MATERIA
            // =============================================

            if (idMateriaParam != null
                    && !idMateriaParam.isBlank()) {

                int idMateria;

                try {

                    idMateria =
                            Integer.parseInt(
                                    idMateriaParam
                            );

                } catch (NumberFormatException e) {

                    JsonResponseUtil.sendMessage(
                            resp,
                            HttpServletResponse.SC_BAD_REQUEST,
                            false,
                            "La materia seleccionada no es valida."
                    );

                    return;
                }

                if (idMateria <= 0) {

                    JsonResponseUtil.sendMessage(
                            resp,
                            HttpServletResponse.SC_BAD_REQUEST,
                            false,
                            "La materia seleccionada no es valida."
                    );

                    return;
                }

                List<Map<String, Object>> mesas =
                        dao.consultarMesas(
                                idJuzgado,
                                idMateria
                        );

                List<Map<String, Object>> mesasRespuesta =
                        new ArrayList<>();

                for (Map<String, Object> mesa : mesas) {

                    Map<String, Object> datos =
                            new HashMap<>(mesa);

                    datos.put(
                            "claveMesa",
                            ""
                    );

                    datos.put(
                            "nombreMesa",
                            mesa.get("nombreMesa")
                    );

                    datos.put(
                            "cargaActual",
                            mesa.get("cargaActual")
                    );

                    mesasRespuesta.add(datos);
                }

                Map<String, Object> response =
                        new HashMap<>();

                response.put("ok", true);

                response.put(
                        "mesas",
                        mesasRespuesta
                );


                JsonResponseUtil.sendJson(
                        resp,
                        HttpServletResponse.SC_OK,
                        response
                );

                return;
            }

            // =============================================
            // CONSULTAR CATALOGO DE MATERIAS
            // =============================================

            List<Map<String, Object>> materias =
                    dao.consultarMaterias();

            Map<String, Object> response =
                    new HashMap<>();

            response.put("ok", true);

            response.put(
                    "materias",
                    materias
            );

            // =============================================
            // CONSULTAR EXPEDIENTES DEL JUZGADO
            // =============================================

            if (esAdministrador(rol)) {

                List<Map<String, Object>> expedientes =
                        dao.consultarExpedientes(
                                idJuzgado,
                                false,
                                false
                        );

                List<Map<String, Object>> resultado =
                        new ArrayList<>();

                for (Map<String, Object> expediente
                        : expedientes) {

                    if (expediente.get("idExpediente")
                            == null) {

                        continue;
                    }

                    Map<String, Object> fila =
                            new HashMap<>(expediente);

                    String partesJson =
                            expediente.get("partesJson")
                                    == null

                                    ? ""

                                    : String.valueOf(
                                    expediente.get(
                                            "partesJson"
                                    )
                            );

                    fila.put(
                            "partes",
                            obtenerResumenPartes(
                                    partesJson
                            )
                    );

                    fila.put(
                            "tipoParte",
                            obtenerTipoParte(
                                    partesJson
                            )
                    );

                    resultado.add(fila);
                }

                response.put(
                        "expedientes",
                        resultado
                );
            }

            JsonResponseUtil.sendJson(
                    resp,
                    HttpServletResponse.SC_OK,
                    response
            );

        } catch (SQLException e) {

            log(
                    "Error al consultar expedientes en Oracle.",
                    e
            );

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse
                            .SC_INTERNAL_SERVER_ERROR,
                    false,
                    "No fue posible consultar los expedientes."
            );

        } catch (IllegalArgumentException e) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    e.getMessage()
            );
        }
    }

    // =====================================================
    // REGISTRAR EXPEDIENTE
    // =====================================================

    @Override
    protected void doPost(
            HttpServletRequest req,
            HttpServletResponse resp
    ) throws IOException {

        req.setCharacterEncoding("UTF-8");

        HttpSession session =
                req.getSession(false);

        if (session == null
                || obtenerIdUsuario(session) == null) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_UNAUTHORIZED,
                    false,
                    "Sesion no activa."
            );

            return;
        }

        String rol =
                (String) session.getAttribute("rol");

        if (!tieneAccesoOficialia(rol)) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_FORBIDDEN,
                    false,
                    "No tiene acceso al modulo de Oficialia."
            );

            return;
        }

        Integer idJuzgado =
                obtenerIdJuzgado(session, rol);

        Integer idUsuario =
                obtenerIdUsuario(session);

        if (idJuzgado == null) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_FORBIDDEN,
                    false,
                    "Su cuenta no tiene un juzgado asignado."
            );

            return;
        }

        String idMateriaStr =
                req.getParameter("idMateria");

        String direccion =
                req.getParameter("direccion");

        String descripcion =
                req.getParameter("descripcion");

        String partesJson =
                req.getParameter("partesJson");

        String nombrePromoventeBusqueda =
                req.getParameter(
                        "nombrePromoventeBusqueda"
                );

        String curpRfcPromoventeBusqueda =
                req.getParameter(
                        "curpRfcPromoventeBusqueda"
                );

        String aceptarDuplicidadParam =
                req.getParameter(
                        "aceptarDuplicidad"
                );

        boolean aceptarDuplicidad =
                "true".equalsIgnoreCase(
                        aceptarDuplicidadParam
                )

                        || "1".equals(
                        aceptarDuplicidadParam
                );

        // El expediente debe contener los datos
        // completos del registro de Oficialia.

        if (idMateriaStr == null
                || idMateriaStr.isBlank()

                || direccion == null
                || direccion.isBlank()

                || descripcion == null
                || descripcion.isBlank()

                || partesJson == null
                || partesJson.isBlank()) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    "Complete la captura de la demanda antes "
                            + "de generar el expediente."
            );

            return;
        }

        int idMateria;

        try {

            idMateria =
                    Integer.parseInt(idMateriaStr);

        } catch (NumberFormatException e) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    "La materia seleccionada no es valida."
            );

            return;
        }

        if (idMateria <= 0) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    "La materia seleccionada no es valida."
            );

            return;
        }

        try {

            OficioMesaDAO dao =
                    new OficioMesaDAO();

            Map<String, Object> resultado =
                    dao.registrarOficio(
                            idMateria,
                            idJuzgado,
                            idUsuario,
                            direccion,
                            descripcion,
                            partesJson,
                            nombrePromoventeBusqueda,
                            curpRfcPromoventeBusqueda,
                            aceptarDuplicidad && "OPERADOR_OFICIALIA".equals(rol)
                                    && session.getAttribute(RevisionDuplicidad.AUTORIZADA) instanceof RevisionDuplicidad revision
                                    ? revision : null,
                            Integer.parseInt(req.getParameter("idMesa") == null
                                    ? "0" : req.getParameter("idMesa"))
                    );

            session.removeAttribute(RevisionDuplicidad.AUTORIZADA);
            JsonResponseUtil.sendJson(
                    resp,
                    HttpServletResponse.SC_CREATED,
                    resultado
            );

        } catch (
                OficioMesaDAO.CoincidenciasException e
        ) {

            Map<String, Object> response =
                    new HashMap<>();

            response.put("ok", false);

            response.put(
                    "duplicado",
                    true
            );

            response.put(
                    "mensaje",
                    e.getMessage()
            );

            response.put(
                    "coincidencias",
                    e.getCoincidencias()
            );

            JsonResponseUtil.sendJson(
                    resp,
                    HttpServletResponse.SC_CONFLICT,
                    response
            );

        } catch (IllegalArgumentException e) {

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse.SC_BAD_REQUEST,
                    false,
                    e.getMessage()
            );

        } catch (SQLException e) {

            log(
                    "Error al registrar expediente en Oracle.",
                    e
            );

            JsonResponseUtil.sendMessage(
                    resp,
                    HttpServletResponse
                            .SC_INTERNAL_SERVER_ERROR,
                    false,
                    "No fue posible registrar el expediente."
            );
        }
    }

    // =====================================================
    // OBTENER RESUMEN DE LAS PARTES
    // =====================================================

    private String obtenerResumenPartes(
            String partesJson
    ) {

        JsonObject partes =
                leerPartes(partesJson);

        if (partes == null) {

            return "";
        }

        String promovente =
                obtenerNombreParte(
                        partes,
                        "promovente"
                );

        String demandado =
                obtenerNombreParte(
                        partes,
                        "demandado"
                );

        boolean denunciaAnonima =
                partes.has("denunciaAnonima")

                        && partes.get("denunciaAnonima")
                        .isJsonPrimitive()

                        && partes.get("denunciaAnonima")
                        .getAsBoolean();

        if (denunciaAnonima) {

            promovente = "Denunciante anonimo";
        }

        if (promovente.isBlank()
                && demandado.isBlank()) {

            return "";
        }

        if (promovente.isBlank()) {

            return demandado;
        }

        if (demandado.isBlank()) {

            return promovente;
        }

        return promovente
                + " / "
                + demandado;
    }

    private String obtenerTipoParte(
            String partesJson
    ) {

        JsonObject partes =
                leerPartes(partesJson);

        if (partes == null) {

            return "";
        }

        String tipoParte =
                texto(
                        partes,
                        "tipoParte"
                );

        if (!tipoParte.isBlank()) {

            return tipoParte;
        }

        JsonElement promovente =
                partes.get("promovente");

        if (promovente != null
                && promovente.isJsonObject()) {

            JsonObject datos =
                    promovente.getAsJsonObject();

            String caracter =
                    texto(
                            datos,
                            "caracter"
                    );

            if (!caracter.isBlank()) {

                return caracter;
            }

            tipoParte =
                    texto(
                            datos,
                            "tipoParte"
                    );

            if (!tipoParte.isBlank()) {

                return tipoParte;
            }
        }

        boolean tienePromovente =
                !obtenerNombreParte(
                        partes,
                        "promovente"
                ).isBlank();

        boolean tieneDemandado =
                !obtenerNombreParte(
                        partes,
                        "demandado"
                ).isBlank();

        if (tienePromovente && tieneDemandado) {

            return "AMBOS";
        }

        if (tienePromovente) {

            return "DEMANDANTE";
        }

        if (tieneDemandado) {

            return "DEMANDADO";
        }

        return "";
    }

    private String obtenerNombreParte(
            JsonObject partes,
            String nombreParte
    ) {

        JsonElement elemento =
                partes.get(nombreParte);

        if (elemento == null
                || !elemento.isJsonObject()) {

            return "";
        }

        return texto(
                elemento.getAsJsonObject(),
                "nombreCompleto"
        );
    }

    private JsonObject leerPartes(
            String partesJson
    ) {

        if (partesJson == null
                || partesJson.isBlank()) {

            return null;
        }

        try {

            JsonElement elemento =
                    JsonParser.parseString(
                            partesJson
                    );

            if (elemento.isJsonObject()) {

                return elemento.getAsJsonObject();
            }

        } catch (JsonParseException e) {

            log(
                    "No fue posible interpretar las partes "
                            + "del expediente.",
                    e
            );
        }

        return null;
    }

    private String texto(
            JsonObject objeto,
            String propiedad
    ) {

        JsonElement elemento =
                objeto.get(propiedad);

        if (elemento == null
                || !elemento.isJsonPrimitive()) {

            return "";
        }

        return elemento
                .getAsString()
                .trim();
    }
}
