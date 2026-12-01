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

            const recursos = {
                "materias.html": ["materia", "idMateria"],
                "distritos.html": ["distrito", "idDistrito"],
                "juzgados.html": ["juzgado", "idJuzgado"]
            };

            const pagina = location.pathname.split("/").pop();
            const recurso = recursos[pagina];

            if (recurso) {

                const [tipo, clave] = recurso;
                const id = datos[clave];

                document.querySelectorAll("button").forEach(boton => {

                    const texto = boton.textContent.trim().toLowerCase();

                    if (texto === "editar " + tipo) {

                        boton.disabled = !id;

                        boton.onclick = () => {
                            location.href =
                                "formulario-" + tipo + ".html?id="
                                + encodeURIComponent(id);
                        };

                    }

                    if (texto === "desactivar " + tipo) {

                        boton.disabled = !id || datos.activo === false;

                        boton.onclick = () => {
                            location.href =
                                "confirmar-baja.html?tipo="
                                + encodeURIComponent(pagina.replace(".html", ""))
                                + "&id=" + encodeURIComponent(id);
                        };

                    }

                });

            }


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


    async function cargarCatalogo(tipo) {

        const datos = await consultar(
            "../../api/admin/catalogos"
        );

        const registros = datos[tipo] || [];

        elemento("tabla-admin").replaceChildren();

        if (!registros.length) {
            filaVacia("No existen registros disponibles.");
            return;
        }

        registros.forEach(item => {

            const estado = item.activo === undefined
                ? (item.estado || "No informado")
                : ([true, 1, "1"].includes(item.activo)
                    ? "Activo" : "Inactivo");

            if (tipo === "juzgados") {

                agregarFila([
                    item.numeroJuzgado || item.idJuzgado,
                    item.nombreJuzgado || item.nombre,
                    item.distrito || item.nombreDistrito || "",
                    estado
                ], item);

            } else if (tipo === "distritos") {

                agregarFila([
                    item.codigo || item.idDistrito,
                    item.nombreDistrito || item.nombre,
                    item.municipio || item.cabecera || "",
                    estado
                ], item);

            }

        });

        mensaje("Catalogo consultado correctamente desde el servidor.");

    }

    async function cargarUsuarios() {

        const datos = await consultar("../../api/admin/users");

        const usuarios = datos.usuarios || [];

        elemento("tabla-admin").replaceChildren();

        if (!usuarios.length) {
            filaVacia("No hay usuarios administrables disponibles.");
            return;
        }

        usuarios.forEach(usuario => {

            agregarFila([
                usuario.claveEmpleado || usuario.clave || usuario.idUsuario,
                usuario.nombreCompleto || usuario.nombre,
                usuario.rol || usuario.nombreRol,
                usuario.estado || (
                    [true, 1, "1"].includes(usuario.activo)
                    ? "Activo" : "Inactivo"
                )
            ], usuario);

        });

        mensaje("Usuarios consultados desde el servidor.");
    }

    async function cargarDistritosFormulario() {

        const campo = elemento("distrito");

        if (!campo) return;

        const datos = await consultar("../../api/admin/catalogos");

        campo.replaceChildren(
            new Option("Seleccionar distrito", "")
        );

        (datos.distritos || []).forEach(distrito => {

            if ([false, 0, "0"].includes(distrito.activo)) return;

            campo.add(new Option(
                distrito.nombreDistrito || distrito.nombre,
                distrito.idDistrito
            ));

        });

        campo.disabled = false;

    }

    async function cargarMaterias() {


        const datos = await consultar(
            "../../api/admin/catalogos"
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
                materia.activo ? "Activo" : "Inactivo"
            ], materia);


        });


        mensaje(
            "Catalogo consultado correctamente desde Oracle."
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


    async function validarFormulario(evento) {

        evento.preventDefault();

        const formulario = evento.currentTarget;

        if (!formulario.reportValidity()) return;

        if (formulario.dataset.enviando === "true") return;

        const pagina = location.pathname.split("/").pop();

        const parametros = new URLSearchParams();

        const url = new URLSearchParams(location.search);

        const valor = id =>
            elemento(id)?.value.trim() || "";

        let destino = "";

        let endpoint = "../../api/admin/catalogos";

        if (pagina === "registrar-usuario.html") {

            const password = elemento("password").value;

            if (password !== elemento("confirmar-password").value) {

                mensaje("Las contrasenas no coinciden.", true);
                return;

            }

            if (new TextEncoder().encode(password).length > 72) {

                mensaje("La contrasena supera la longitud permitida.", true);
                return;

            }

            endpoint = "../../api/admin/users";

            parametros.set("accion", "crear");
            parametros.set("nombreCompleto", valor("nombre"));
            parametros.set("correo", valor("correo"));
            parametros.set("telefono", valor("telefono"));
            parametros.set("cargo", valor("cargo"));
            parametros.set("password", password);
            parametros.set("rol", valor("rol"));
            parametros.set("idJuzgado", sesion.idJuzgado);

            destino = "usuarios.html";

        } else

        if (pagina === "formulario-juzgado.html") {

            const id = url.get("idJuzgado") || url.get("id");

            parametros.set(
                "accion",
                id ? "editarJuzgado" : "crearJuzgado"
            );

            if (id) parametros.set("idJuzgado", id);

            parametros.set("numeroJuzgado", valor("numero"));
            parametros.set("nombreJuzgado", valor("nombre"));
            parametros.set("idDistrito", valor("distrito"));

            destino = "juzgados.html";

        }


        else if (pagina === "formulario-materia.html") {

            const id = url.get("idMateria") || url.get("id");

            parametros.set(
                "accion",
                id ? "editarMateria" : "crearMateria"
            );

            if (id) parametros.set("idMateria", id);

            parametros.set("nombreMateria", valor("nombre"));
            parametros.set("codigo", valor("codigo"));
            parametros.set("descripcion", valor("descripcion"));

            destino = "materias.html";

        } else if (pagina === "formulario-distrito.html") {

            const id = url.get("idDistrito") || url.get("id");

            parametros.set(
                "accion",
                id ? "editarDistrito" : "crearDistrito"
            );

            if (id) parametros.set("idDistrito", id);

            parametros.set("nombreDistrito", valor("nombre"));
            parametros.set("codigo", valor("codigo"));
            parametros.set("municipio", valor("cabecera"));

            destino = "distritos.html";

        } else {

            servicioPendiente();
            return;

        }

        if (valor("estado") === "INACTIVO") {

            mensaje(
                "La desactivacion debe realizarse mediante la operacion de baja.",
                true
            );

            return;
        }

        if (!confirm("Confirmar los datos del registro?")) return;

        formulario.dataset.enviando = "true";

        const botones = Array.from(
            formulario.querySelectorAll('button[type="submit"]')
        );

        botones.forEach(boton => boton.disabled = true);

        try {

            const respuesta = await fetch(endpoint,
                {
                    method: "POST",
                    credentials: "same-origin",
                    headers: {
                        "Content-Type":
                            "application/x-www-form-urlencoded; charset=UTF-8"
                    },
                    body: parametros.toString()
                }
            );

            const datos = await respuesta.json();

            if (!respuesta.ok || datos.ok !== true) {

                throw new Error(
                    datos.mensaje || "No se pudo guardar el registro."
                );

            }

            mensaje(
                datos.mensaje || "Registro guardado correctamente."
            );

            alert(datos.mensaje || "Registro guardado correctamente.");

            location.href = destino;

        } catch (error) {

            mensaje(error.message, true);

        } finally {

            formulario.dataset.enviando = "false";

            botones.forEach(boton => boton.disabled = false);

        }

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


    async function recuperarEdicionCatalogo() {

        const pagina = location.pathname.split("/").pop();

        const tipos = {
            "formulario-materia.html": ["materias", "idMateria"],
            "formulario-distrito.html": ["distritos", "idDistrito"],
            "formulario-juzgado.html": ["juzgados", "idJuzgado"]
        };

        const tipo = tipos[pagina];

        if (!tipo) return;

        const parametros = new URLSearchParams(location.search);
        const id = parametros.get("id") || parametros.get(tipo[1]);

        if (!id) return;

        const formulario = elemento("form-admin");

        try {

            const datos = await consultar("../../api/admin/catalogos");

            const registro = (datos[tipo[0]] || []).find(
                item => String(item[tipo[1]]) === String(id)
            );

            if (!registro) {
                throw new Error("Registro no encontrado o no autorizado.");
            }

            llenar("nombre",
                registro.nombreMateria ||
                registro.nombreDistrito ||
                registro.nombreJuzgado ||
                registro.nombre
            );

            llenar("codigo", registro.codigo);
            llenar("descripcion", registro.descripcion);
            llenar("cabecera", registro.cabecera || registro.municipio);
            llenar("numero", registro.numeroJuzgado);
            llenar("distrito", registro.idDistrito);
            llenar("estado", registro.activo ? "ACTIVO" : "INACTIVO");

            mensaje("Registro recuperado correctamente para su edicion.");

        } catch (error) {

            formulario.querySelectorAll("input, select, textarea, button")
                .forEach(campo => campo.disabled = true);

            throw error;

        }

    }

    async function configurarBajaReal() {

        const parametros = new URLSearchParams(location.search);

        const tipo = parametros.get("tipo");
        const id = parametros.get("id");

        const recursos = {
            materias: ["idMateria", "eliminarMateria", "nombreMateria"],
            distritos: ["idDistrito", "eliminarDistrito", "nombreDistrito"],
            juzgados: ["idJuzgado", "eliminarJuzgado", "nombreJuzgado"]
        };

        const recurso = recursos[tipo];

        if (!recurso || !id) {
            mensaje("Selecciona un registro valido.", true);
            return;
        }

        const datos = await consultar("../../api/admin/catalogos");

        const registro = (datos[tipo] || []).find(
            item => String(item[recurso[0]]) === String(id)
        );

        if (!registro) {
            mensaje("Registro no encontrado.", true);
            return;
        }

        llenar("recurso", registro[recurso[2]] || registro.nombre);
        llenar("estado", registro.activo ? "ACTIVO" : "INACTIVO");

        const cancelar = elemento("btn-cancelar");

        if (cancelar) cancelar.href = listas[tipo];

        const boton = Array.from(
            document.querySelectorAll("button")
        ).find(item =>
            item.textContent.trim().toLowerCase()
                .startsWith("confirmar")
        );

        if (!boton) return;

        boton.disabled = registro.activo !== true;

        boton.onclick = async () => {

            if (!confirm("Confirmas la desactivacion del registro?")) return;

            boton.disabled = true;

            try {

                const cuerpo = new URLSearchParams();

                cuerpo.set("accion", recurso[1]);
                cuerpo.set(recurso[0], id);

                const respuesta = await fetch(
                    "../../api/admin/catalogos",
                    {
                        method: "POST",
                        credentials: "same-origin",
                        headers: {
                            "Content-Type":
                                "application/x-www-form-urlencoded; charset=UTF-8"
                        },
                        body: cuerpo.toString()
                    }
                );

                const resultado = await respuesta.json();

                if (!respuesta.ok || resultado.ok !== true) {
                    throw new Error(
                        resultado.mensaje || "No se pudo desactivar."
                    );
                }

                alert(resultado.mensaje || "Registro desactivado.");

                location.href = listas[tipo];

            } catch (error) {

                mensaje(error.message, true);
                boton.disabled = false;

            }

        };

    }

    async function iniciar(pagina) {


        try {


            await verificarSesion();


            configurarFormulario();

            if (location.pathname.endsWith("formulario-juzgado.html")) {
                await cargarDistritosFormulario();
            }


            await recuperarEdicionCatalogo();
            switch (pagina) {


                case "usuarios":


                    await cargarUsuarios();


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


                    await cargarCatalogo("juzgados");


                    break;


                case "distritos":


                    await cargarCatalogo("distritos");


                    break;


                case "materias":


                    await cargarMaterias();


                    break;


                case "baja":


                    await configurarBajaReal();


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