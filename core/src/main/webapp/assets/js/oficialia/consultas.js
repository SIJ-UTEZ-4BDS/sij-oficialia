'use strict';

const vista = document.body.dataset.vista;
const porId = id => document.getElementById(id);

async function consultar(ruta) {
    const respuesta = await fetch(`../../api/${ruta}`, {
        credentials: 'same-origin',
        cache: 'no-store',
        headers: { Accept: 'application/json' }
    });
    if (respuesta.status === 401) {
        location.replace('../../index.html');
        throw new Error('Vuelve a iniciar sesión.');
    }
    const datos = await respuesta.json();
    if (!respuesta.ok || !datos.ok) {
        throw new Error(datos.mensaje || `No se pudo completar la consulta (HTTP ${respuesta.status}).`);
    }
    return datos;
}

function agregarDato(contenedor, etiqueta, valor) {
    const grupo = document.createElement('div');
    const termino = document.createElement('dt');
    const dato = document.createElement('dd');
    termino.textContent = etiqueta;
    dato.textContent = valor || '—';
    grupo.append(termino, dato);
    contenedor.append(grupo);
}

function mostrarBandeja(expedientes) {
    const filtro = porId('filtro-expedientes');
    const cuerpo = porId('filas-expedientes');
    const estado = porId('estado-bandeja');

    function dibujar() {
        const texto = filtro.value.trim().toLocaleLowerCase('es-MX');
        const resultados = expedientes.filter(expediente =>
            [expediente.folio, expediente.numeroExpediente, expediente.materia, expediente.estatus, expediente.mesa, expediente.fechaRecepcion, expediente.fechaRadicacion]
                .some(valor => String(valor ?? '').toLocaleLowerCase('es-MX').includes(texto))
        );

        cuerpo.replaceChildren();
        for (const expediente of resultados) {
            const fila = cuerpo.insertRow();
            const primeraCelda = fila.insertCell();
            const folio = String(expediente.folio || '');

            if (folio) {
                const enlace = document.createElement('a');
                const parametros = new URLSearchParams({
                    folio,
                    fuente: expediente.fuente || ''
                });
                enlace.href = `detalle-expediente.html?${parametros}`;
                enlace.textContent = folio;
                primeraCelda.append(enlace);
            } else {
                primeraCelda.textContent = 'Sin folio';
            }

            for (const valor of [expediente.materia, expediente.estatus, expediente.mesa]) {
                fila.insertCell().textContent = valor || '—';
            }
        }

        estado.textContent = resultados.length
            ? `${resultados.length} expediente(s)`
            : 'No se encontraron expedientes.';
    }

    filtro.disabled = false;
    filtro.addEventListener('input', dibujar);
    dibujar();
}

function mostrarDetalle(expedientes, sesion) {
    const parametros = new URLSearchParams(location.search);
    const folio = parametros.get('folio');
    const fuente = parametros.get('fuente') || '';
    const expediente = folio && expedientes.find(item =>
        item.folio === folio && (item.fuente || '') === fuente
    );

    if (!expediente) {
        throw new Error('Selecciona un expediente disponible en tu bandeja.');
    }

    porId('titulo-expediente').textContent =
        [expediente.folio, expediente.materia].filter(Boolean).join(' / ');
    const datos = porId('datos-expediente');
    agregarDato(datos, 'Juzgado de origen', sesion.nombreJuzgado);
    agregarDato(datos, 'Estado actual', expediente.estatus);
    agregarDato(datos, 'Mesa', expediente.mesa);
    agregarDato(datos, 'Fecha de registro', expediente.fecha);
}

async function iniciar() {
    const sesion = await consultar('auth/session');

    if (!['ADMIN_OFICIALIA', 'OPERADOR_OFICIALIA'].includes(sesion.rol)) {
        throw new Error('Esta vista requiere una cuenta de Oficialía.');
    }

    porId('consulta-usuario').textContent = sesion.nombreCompleto || 'Usuario';
    porId('consulta-rol').textContent = sesion.rol;

    if (vista === 'perfil') {
        const datos = porId('datos-perfil');
        agregarDato(datos, 'Nombre completo', sesion.nombreCompleto);
        agregarDato(datos, 'Correo institucional', sesion.correo);
        agregarDato(datos, 'Rol institucional', sesion.rol);
        agregarDato(datos, 'Juzgado asignado', sesion.nombreJuzgado);
        return;
    }

    const { expedientes } = await consultar('oficialia/mesas-oficio?accion=expedientes');
    if (!Array.isArray(expedientes)) throw new Error('La API no devolvió una lista de expedientes.');

    if (vista === 'bandeja') {
        mostrarBandeja(expedientes);
    } else {
        mostrarDetalle(expedientes, sesion);
    }
}

iniciar().catch(error => {
    const aviso = porId('consulta-error');
    aviso.textContent = error.message;
    aviso.hidden = false;
    const estado = porId('estado-bandeja');
    if (estado) estado.hidden = true;
});