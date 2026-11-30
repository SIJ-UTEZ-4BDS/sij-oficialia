"use strict";


const AdministracionOficialia = (() => {


    const API = "../../api/oficialia/mesas-oficio";


    let sesion = null;
    let seleccionado = null;


    const listas = {
        usuarios: "usuarios.html",
        juzgados: "juzgados.html",
        distritos: "distritos.html",
        materias: "materias.html"
    };


    function elemento(id) {
        return document.getElementById(id);
    }


    function llenar(id, valor) {
        const campo = elemento(id);


        if (campo) {
            campo.value = valor ?? "";
        }
    }


    function mensaje(texto, error = false) {


        const aviso = elemento("mensaje-admin");


        if (!aviso) return;


        aviso.textContent = texto;
        aviso.className = error
            ? "adm-message error"
            : "adm-message";


        aviso.hidden = false;
    }


    async function consultar(url) {


        const respuesta = await fetch(url, {
            credentials: "same-origin",
            cache: "no-store"
        });


        if (respuesta.status === 401) {
            location.replace("../../index.html");


            throw new Error("La sesión ha expirado.");
        }


        const datos = await respuesta.json();


        if (!respuesta.ok || datos.ok === false) {
            throw new Error(
                datos.mensaje || "No se pudo consultar la información."
            );
        }


        return datos;
    }


    async function verificarSesion() {


        sesion = await consultar("../../api/auth/session");


        if (!sesion.ok) {
            location.replace("../../index.html");


            throw new Error("Sesión no disponible.");
        }


        if (sesion.rol !== "ADMIN_OFICIALIA") {


            throw new Error(
                "No tienes permisos de administración de Oficialía."
            );
        }


        await FlujoOficialia.iniciar();


        document.querySelectorAll(".ofi-nav a").forEach(link => {
            link.removeAttribute("aria-current");
        });


        const breadcrumb = document.querySelector(
            ".ofi-breadcrumb span:last-child"
        );


        if (breadcrumb) {
            breadcrumb.textContent = "Administración";
        }


        const contenido = elemento("contenido-admin");


        if (contenido) {
            contenido.hidden = false;
        }
    }


    function filaVacia(texto, columnas = 4) {


        const tabla = elemento("tabla-admin");


        if (!tabla) return;


        tabla.replaceChildren();


        const fila = tabla.insertRow();
        const celda = fila.insertCell();


        celda.colSpan = columnas;
        celda.textContent = texto;
    }


    function agregarFila(valores, datos) {


        const tabla = elemento("tabla-admin");
        const fila = tabla.insertRow();


        valores.forEach(valor => {
            fila.insertCell().textContent = valor ?? "No disponible";
        });


        fila.dataset.selectable = "true";
        fila.tabIndex = 0;
        fila.setAttribute("aria-selected", "false");


        function seleccionar() {


            tabla.querySelectorAll("tr").forEach(item => {


                item.classList.remove("adm-selected");
                item.setAttribute("aria-selected", "false");


            });


            fila.classList.add("adm-selected");
            fila.setAttribute("aria-selected", "true");


            seleccionado = datos;


            const boton = elemento("btn-detalle");


            if (boton) {
                boton.disabled = false;
            }
        }


        fila.addEventListener("click", seleccionar);


        fila.addEventListener("keydown", evento => {


            if (evento.key === "Enter" || evento.key === " ") {


                evento.preventDefault();
                seleccionar();


            }


        });
    }


    async function cargarMaterias() {


        const datos = await consultar(
            API + "?accion=materias"
        );


        const materias = datos.materias || [];


        elemento("tabla-admin").replaceChildren();


        if (!materias.length) {


            filaVacia("No hay materias disponibles.");
            return;


        }


        materias.forEach(materia => {


            agregarFila([
                materia.codigo || materia.idMateria,
                materia.nombreMateria,
                materia.descripcion || "No disponible",
                materia.estado || "No informado"
            ], materia);


        });


        mensaje(
            "Catálogo consultado. La administración de altas, cambios y bajas requiere integración con Oracle."
        );
    }


    async function cargarAuditoria() {


        const datos = await consultar(
            API + "?accion=auditoria"
        );


        const eventos = datos.eventos || [];


        elemento("tabla-admin").replaceChildren();


        if (!eventos.length) {


            filaVacia("No existen movimientos registrados.");
            return;


        }


        eventos.forEach(evento => {


            agregarFila([
                evento.fecha,
                evento.responsable,
                evento.campo,
                (evento.valorAnterior || "—")
                + " → "
                + (evento.valorNuevo || "—")
            ], evento);


        });


        mensaje(
            "Se muestran los movimientos disponibles de los expedientes de tu juzgado."
        );
    }


    function mostrarDetalle() {


        if (!seleccionado) {
            mensaje("Selecciona un movimiento.", true);
            return;
        }


        elemento("detalle-auditoria").textContent = [
            "Folio: " + (seleccionado.folio || "No disponible"),
            "Fecha: " + (seleccionado.fecha || "No disponible"),
            "Usuario: " + (seleccionado.responsable || "No disponible"),
            "Campo: " + (seleccionado.campo || "No disponible"),
            "Valor anterior: " + (seleccionado.valorAnterior || "—"),
            "Valor nuevo: " + (seleccionado.valorNuevo || "—")
        ].join("\n\n");


        elemento("dialogo-auditoria").showModal();
    }


    function cerrarDetalle() {
        elemento("dialogo-auditoria").close();
    }


    function servicioPendiente() {


        mensaje(
            "Esta operación requiere conectar el servicio administrativo y verificar los permisos en Oracle.",
            true
        );
    }


    function validarFormulario(evento) {


        evento.preventDefault();


        const formulario = evento.currentTarget;


        if (!formulario.reportValidity()) {
            return;
        }


        servicioPendiente();
    }


    function configurarFormulario() {


        const formulario = elemento("form-admin");


        if (formulario) {
            formulario.addEventListener(
                "submit",
                validarFormulario
            );
        }
    }


    function configurarBaja() {


        const tipo = new URLSearchParams(
            location.search
        ).get("tipo");


        llenar("recurso", tipo || "Sin recurso seleccionado");
        llenar("estado", "No verificado");


        const cancelar = elemento("btn-cancelar");


        if (cancelar) {
            cancelar.href = listas[tipo] || "administracion.html";
        }


        mensaje(
            "La baja lógica requiere verificar el registro, las dependencias y los permisos en el servidor."
        );
    }


    async function iniciar(pagina) {


        try {


            await verificarSesion();


            configurarFormulario();


            switch (pagina) {


                case "usuarios":


                    filaVacia(
                        "Pendiente de conectar la consulta de usuarios de tu juzgado."
                    );


                    break;


                case "registrar-usuario":


                    llenar("juzgado", sesion.nombreJuzgado);


                    break;


                case "editar-usuario":


                    mensaje(
                        "La edición requiere recuperar un usuario autorizado desde el servidor."
                    );


                    break;


                case "juzgados":


                    filaVacia(
                        "Pendiente de conectar el catálogo judicial."
                    );


                    break;


                case "distritos":


                    filaVacia(
                        "Pendiente de conectar el catálogo de distritos."
                    );


                    break;


                case "materias":


                    await cargarMaterias();


                    break;


                case "baja":


                    configurarBaja();


                    break;


                case "auditoria":


                    await cargarAuditoria();


                    break;
            }


        } catch (error) {


            mensaje(error.message, true);


        }
    }


    return {
        iniciar,
        mostrarDetalle,
        cerrarDetalle,
        servicioPendiente
    };


})();