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
            API + '?accion=expedientes'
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


    async function mostrarAnexos() {
        texto('titulo-expediente', (expediente.numeroExpediente || expediente.folio) + ' / Anexos');
        const tabla = elemento('tabla-anexos');
        tabla.replaceChildren();
        try {
            const idRegistro = Number(expediente.idRegistro);
            if (!Number.isSafeInteger(idRegistro) || idRegistro <= 0) throw new Error('Registro no disponible.');
            const base = '../../api/oficialia/anexos?idRegistro=' + idRegistro;
            const respuesta = await fetch(base, {credentials: 'same-origin', cache: 'no-store'});
            const datos = await respuesta.json();
            if (!respuesta.ok || !datos.ok) throw new Error(datos.mensaje || 'No se pudieron consultar los anexos.');
            for (const anexo of datos.anexos) {
                const fila = tabla.insertRow();
                fila.insertCell().textContent = anexo.nombreArchivo;
                fila.insertCell().textContent = anexo.tipoDocumento;
                fila.insertCell().textContent = anexo.fechaCarga.replace('T', ' ').slice(0,16);
                const celda = fila.insertCell();
                if (anexo.disponible) {
                    const enlace = document.createElement('a');
                    enlace.href = base + '&idAnexo=' + encodeURIComponent(anexo.idAnexo);
                    enlace.textContent = 'Descargar';
                    celda.appendChild(enlace);
                } else celda.textContent = 'No disponible en este servidor';
            }
            if (!datos.anexos.length) {
                const celda = tabla.insertRow().insertCell();
                celda.colSpan = 4;
                celda.textContent = 'Sin anexos registrados.';
            }
        } catch (error) {
            const celda = tabla.insertRow().insertCell();
            celda.colSpan = 4;
            celda.textContent = error.message;
        }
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
        const entrada = elemento('archivo-anexo');
        const tipo = elemento('tipo-anexo');
        const mensaje = elemento('mensaje-expediente');
        const boton = document.querySelector('#zona-anexo button');
        const archivo = entrada.files[0];
        mensaje.hidden = false;
        if (!archivo || !tipo.value || !archivo.name.toLowerCase().endsWith('.pdf') || archivo.size < 5 || archivo.size > 10 * 1024 * 1024) {
            mensaje.textContent = 'Selecciona el tipo y un PDF de hasta 10 MB.';
            return;
        }
        if (boton.disabled) return;
        boton.disabled = true;
        try {
            if (await archivo.slice(0,5).text() !== '%PDF-') throw new Error('El archivo no tiene firma PDF.');
            const datos = new FormData();
            datos.append('idRegistro', String(expediente.idRegistro));
            datos.append('tipoDocumento', tipo.value);
            datos.append('archivo', archivo);
            const respuesta = await fetch('../../api/oficialia/anexos', {
                method: 'POST', credentials: 'same-origin', headers: {'X-Oficialia': '1'}, body: datos
            });
            const resultado = await respuesta.json();
            if (!respuesta.ok || !resultado.ok) throw new Error(resultado.mensaje || 'No se pudo guardar el anexo.');
            entrada.value = '';
            tipo.value = '';
            mensaje.textContent = 'Anexo guardado correctamente.';
            await mostrarAnexos();
        } catch (error) {
            mensaje.textContent = error.message;
        } finally { boton.disabled = false; }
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

    async function consultarSegundaInstancia() {
        const datos = await consultar('../../api/oficialia/segunda-instancia?idExpediente=' + encodeURIComponent(expediente.idExpediente));
        return datos.situacion;
    }

    function avisoSegunda(datos) {
        const audiencia = datos.audienciaFinalizada
            ? 'Existe una audiencia finalizada; no acredita por si sola una resolucion definitiva.'
            : 'No se encontro una audiencia finalizada.';
        const toca = datos.folioToca
            ? ' Toca existente: ' + datos.folioToca + ' (' + (datos.estadoToca || 'sin estado') + '). No se permite duplicarla.'
            : ' No se puede registrar una nueva toca hasta verificar la resolucion previa.';
        return audiencia + toca;
    }

    async function selectorSegundaInstancia() {
        const campo = elemento('expediente');
        if (!campo) return;
        const lista = await recuperarExpedientes();
        const selector = document.createElement('select');
        selector.setAttribute('aria-label','Seleccionar expediente de origen');
        selector.style.width = '100%';
        selector.style.marginBottom = '8px';
        selector.add(new Option('Seleccionar expediente existente', ''));
        lista.forEach(item => selector.add(new Option((item.numeroExpediente || item.folio) + ' - ' + item.materia, item.folio)));
        selector.value = obtenerFolio() || '';
        campo.before(selector);
        selector.addEventListener('change', () => {
            if (!selector.value) return;
            guardarFolio(selector.value);
            location.href = 'solicitud-segunda-instancia.html?folio=' + encodeURIComponent(selector.value);
        });
    }

    async function mostrarSolicitud() {
        const datos = await consultarSegundaInstancia();
        llenar('expediente', datos.numeroExpediente);
        llenar('materia', expediente.materia);
        llenar('distrito', datos.distrito || 'No disponible');
        llenar('estado', datos.folioToca ? (datos.estadoToca || 'Toca existente') : 'Resolucion pendiente de verificar');
        const info = document.querySelector('.exp-info p');
        if (info) info.textContent = 'Consulta del expediente, su toca existente y las salas compatibles. El registro requiere verificar la resolucion previa.';
        mensaje(avisoSegunda(datos));
    }

    async function mostrarSala() {
        const datos = await consultarSegundaInstancia();
        llenar('expediente', datos.numeroExpediente);
        llenar('distrito', datos.distrito || 'No disponible');
        const sala = elemento('sala');
        const magistrado = elemento('magistrado');
        const salas = datos.salas || [];
        sala.replaceChildren(new Option('Seleccionar sala', ''));
        magistrado.replaceChildren(new Option('Vinculado a la sala', ''));
        magistrado.disabled = true;
        salas.forEach(item => sala.add(new Option(item.nombreSala || 'Sala ' + item.idSala, String(item.idSala))));
        sala.disabled = salas.length === 0;
        sala.addEventListener('change', () => {
            const seleccion = salas.find(item => String(item.idSala) === sala.value);
            magistrado.replaceChildren(new Option(seleccion ? (seleccion.magistrado || 'Nombre no disponible') : 'Vinculado a la sala', seleccion ? String(seleccion.idMagistrado) : ''));
        });
        const generar = elemento('btn-generar-toca');
        if (generar) { generar.disabled = true; generar.removeAttribute('data-requiere-expediente'); }
        document.querySelectorAll('[data-requiere-expediente]').forEach(boton => {
            boton.disabled = true;
            boton.removeAttribute('data-requiere-expediente');
        });
        const info = document.querySelector('.exp-info p');
        if (info) info.textContent = 'Consulta de salas y magistrados vinculados. No se registra ni se modifica una toca en esta pantalla.';
        mensaje(avisoSegunda(datos) + (salas.length ? '' : ' No hay salas compatibles con magistrado asignado en este distrito.'));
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
            if (pagina === 'solicitud') {
                await selectorSegundaInstancia();
                if (!obtenerFolio()) return;
            }
            await recuperarExpediente();


            switch (pagina) {


                case 'detalle':
                    mostrarDetalle();
                    break;


                case 'anexos':
                    await mostrarAnexos();
                    break;


                case 'mesas':
                    await mostrarMesas();
                    break;


                case 'solicitud':
                    await mostrarSolicitud();
                    break;


                case 'sala':
                    await mostrarSala();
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