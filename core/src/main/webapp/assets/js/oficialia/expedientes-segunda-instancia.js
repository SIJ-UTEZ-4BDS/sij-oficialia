const ExpedientesOficialia = (() => {


    const API = '../../api/oficialia/mesas-oficio';
    const CLAVE = 'oficialia_expediente_seleccionado';


    let expediente = null;
    let sesion = null;


    function elemento(id) {
        return document.getElementById(id);
    }


    function texto(id, valor) {
        const item = elemento(id);


        if (item) {
            item.textContent = valor ?? '';
        }
    }


    function llenar(id, valor) {
        const item = elemento(id);


        if (item) {
            item.value = valor ?? '';
        }
    }


    function mensaje(valor, error = false) {
        const item = elemento('mensaje-expediente');


        if (!item) return;


        item.textContent = valor;
        item.className = error
            ? 'exp-message error'
            : 'exp-message';


        item.hidden = false;
    }


    function guardarFolio(folio) {
        sessionStorage.setItem(CLAVE, String(folio));
    }


    function obtenerFolio() {
        const parametros = new URLSearchParams(location.search);


        return parametros.get('folio')
            || sessionStorage.getItem(CLAVE);
    }


    function ir(pagina) {
        const folio = obtenerFolio();


        location.href = folio
            ? pagina + '?folio=' + encodeURIComponent(folio)
            : pagina;
    }


    async function consultar(url, opciones = {}) {


        const respuesta = await fetch(url, {
            credentials: 'same-origin',
            cache: 'no-store',
            ...opciones
        });


        if (respuesta.status === 401) {
            sessionStorage.removeItem(CLAVE);
            location.replace('../../index.html');


            throw new Error('La sesión ha expirado.');
        }


        const datos = await respuesta.json();


        if (!respuesta.ok || datos.ok === false) {
            throw new Error(
                datos.mensaje || 'No fue posible completar la consulta.'
            );
        }


        return datos;
    }


    async function iniciarSesion() {


        await FlujoOficialia.iniciar();


        sesion = await consultar(
            '../../api/auth/session'
        );


        if (!sesion.ok) {
            throw new Error('Sesión no disponible.');
        }


        return sesion;
    }


    async function recuperarExpedientes() {


        const datos = await consultar(
            API + '?accion=historial'
        );


        return (datos.expedientes || []).filter(item => {


            const activo = item.activo !== false
                && item.activo !== 0
                && item.activo !== '0';


            return activo && Number(item.idExpediente) > 0
                && String(item.estatus).toUpperCase()
                !== 'IMPROCEDENTE';


        });
    }


    async function recuperarExpediente() {

        const folio = obtenerFolio();

        const expedientes = await recuperarExpedientes();

        if (!folio) {

            const tabla = elemento('tabla-mesas');

            if (tabla) {

                tabla.replaceChildren();

                const fila = tabla.insertRow();
                const celda = fila.insertCell();

                celda.colSpan = 4;

                const selector = document.createElement('select');

                selector.style.width = '100%';
                selector.style.padding = '12px';

                selector.add(
                    new Option('Seleccionar expediente', '')
                );

                expedientes.forEach(item => {

                    selector.add(new Option(
                        (item.numeroExpediente || item.folio)
                        + ' - ' + item.materia,
                        item.folio
                    ));

                });

                selector.addEventListener('change', () => {

                    if (!selector.value) return;

                    guardarFolio(selector.value);

                    location.href =
                        'mesas-primera-instancia.html?folio='
                        + encodeURIComponent(selector.value);

                });

                celda.appendChild(selector);

            }

            throw new Error(
                'Selecciona un expediente para consultar su mesa.'
            );

        }

        expediente = expedientes.find(item =>
            String(item.folio) === String(folio)
        );

        if (!expediente) {
            throw new Error(
                'El expediente no existe o no pertenece a tu juzgado.'
            );
        }

        guardarFolio(expediente.folio);

        return expediente;

    }

function activarMenu(seccion) {


        document.querySelectorAll('.ofi-nav a').forEach(link => {


            link.removeAttribute('aria-current');


            const nombre = link.textContent.trim();


            if (nombre === 'Expedientes') {
                link.href = 'bandeja-expedientes.html';
            }


            if (nombre === 'Mesas') {
                link.href = 'mesas-primera-instancia.html';
            }


            if (nombre === 'Segunda instancia') {
                link.href = 'solicitud-segunda-instancia.html';
            }


            if (nombre === seccion) {
                link.setAttribute('aria-current', 'page');
            }


        });


        const breadcrumb = document.querySelector(
            '.ofi-breadcrumb span:last-child'
        );


        if (breadcrumb) {
            breadcrumb.textContent = seccion;
        }
    }


    function fecha(valor) {


        if (!valor) return 'No disponible';


        const coincidencia = String(valor).match(
            /^(\d{4})-(\d{2})-(\d{2})/
        );


        if (coincidencia) {
            return coincidencia[3] + '/'
                + coincidencia[2] + '/'
                + coincidencia[1];
        }


        return String(valor);
    }


    function mostrarDetalle() {


        texto(
            'titulo-expediente',
            (expediente.numeroExpediente || expediente.folio) + ' / '
            + (expediente.materia || 'Sin materia')
        );


        llenar(
            'juzgado',
            expediente.juzgado || sesion.nombreJuzgado || 'No disponible'
        );


        llenar(
            'estado',
            expediente.estatus || 'No disponible'
        );


        llenar(
            'mesa',
            expediente.mesa || 'Sin asignar'
        );


        llenar(
            'fecha',
            fecha(expediente.fechaRadicacion || expediente.fecha)
        );
    }


    function mostrarAnexos() {


        texto(
            'titulo-expediente',
            expediente.folio + ' / Anexos'
        );


        const tabla = elemento('tabla-anexos');


        tabla.replaceChildren();


        const fila = tabla.insertRow();
        const celda = fila.insertCell();


        celda.colSpan = 4;
        celda.textContent =
            'La consulta de documentos requiere conectar el almacenamiento institucional.';
    }


    async function validarPDF(archivo) {


        if (!archivo) {
            throw new Error('Selecciona un archivo PDF.');
        }


        if (!archivo.name.toLowerCase().endsWith('.pdf')) {
            throw new Error('Solo se permiten archivos PDF.');
        }


        const encabezado = await archivo.slice(0, 5).text();


        if (encabezado !== '%PDF-') {
            throw new Error('El archivo seleccionado no es un PDF válido.');
        }


        if (archivo.size > 10 * 1024 * 1024) {
            throw new Error('El archivo supera los 10 MB permitidos.');
        }


        return true;
    }


    function prepararAnexo() {


        elemento('zona-anexo').hidden = false;
    }


    async function validarAnexo() {


        try {


            const archivo = elemento('archivo-anexo').files[0];


            await validarPDF(archivo);


            mensaje(
                'PDF validado: ' + archivo.name
                + '. La carga definitiva al servidor está pendiente.'
            );


        } catch (error) {


            mensaje(error.message, true);


        }
    }


    async function mostrarMesas() {

        llenar('materia', expediente.materia);

        llenar(
            'juzgado',
            expediente.juzgado || sesion.nombreJuzgado || ''
        );

        const tabla = elemento('tabla-mesas');

        tabla.replaceChildren();

        const datos = await consultar(
            API + '?accion=mesas&idMateria='
            + encodeURIComponent(expediente.idMateria)
        );

        const mesas = datos.mesas || [];

        if (!mesas.length) {

            const fila = tabla.insertRow();
            const celda = fila.insertCell();

            celda.colSpan = 4;
            celda.textContent = 'No existen mesas compatibles disponibles.';

        }

        mesas.forEach(mesa => {

            const fila = tabla.insertRow();

            const asignada =
                Number(mesa.idMesa) === Number(expediente.idMesa);

            [
                mesa.nombreMesa || mesa.nombre,
                expediente.materia,
                mesa.cargaActual ?? 'No disponible',
                asignada ? 'Asignada' : mesa.estado
            ].forEach(valor => {

                fila.insertCell().textContent = valor ?? '';

            });

        });

        mensaje(
            expediente.idMesa
                ? 'Mesa asignada: ' + expediente.mesa
                : 'El expediente no tiene una mesa asignada.'
        );

        const boton = elemento('btn-asignar');

        if (boton) {
            boton.disabled = true;
            boton.removeAttribute('data-requiere-expediente');
        }

    }

function mostrarSolicitud() {


        llenar('expediente', expediente.folio);
        llenar('materia', expediente.materia);


        llenar(
            'distrito',
            expediente.distrito
            || sesion.nombreDistrito
            || 'No disponible'
        );


        llenar('estado', 'Sin registrar');
    }


    function mostrarSala() {


        llenar('expediente', expediente.folio);


        llenar(
            'distrito',
            expediente.distrito
            || sesion.nombreDistrito
            || 'No disponible'
        );


        mensaje(
            'La disponibilidad de Salas y Magistrados deberá consultarse en el módulo de Tocas.'
        );
    }


    function mostrarAlternativa() {


        llenar(
            'motivo',
            'Sin Sala local disponible'
        );


        mensaje(
            'Pendiente de verificar la disponibilidad de Salas y distritos en el servidor.'
        );
    }


    async function iniciar(pagina, seccion) {


        try {


            await iniciarSesion();


            activarMenu(seccion);


            await recuperarExpediente();


            switch (pagina) {


                case 'detalle':
                    mostrarDetalle();
                    break;


                case 'anexos':
                    mostrarAnexos();
                    break;


                case 'mesas':
                    await mostrarMesas();
                    break;


                case 'solicitud':
                    mostrarSolicitud();
                    break;


                case 'sala':
                    mostrarSala();
                    break;


                case 'alternativa':
                    mostrarAlternativa();
                    break;
            }


            document.querySelectorAll(
                '[data-requiere-expediente]'
            ).forEach(item => {


                item.disabled = false;


            });


        } catch (error) {


            mensaje(error.message, true);


        }
    }


    return {
        iniciar,
        ir,
        guardarFolio,
        prepararAnexo,
        validarAnexo
    };


})();