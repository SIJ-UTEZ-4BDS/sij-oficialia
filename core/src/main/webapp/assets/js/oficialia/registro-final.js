"use strict";

const RegistroFinal = {

    firma(demanda) {

        return JSON.stringify({
            idJuzgado: demanda.idJuzgado,
            idMateria: demanda.idMateria,
            tipoTramite: demanda.tipoTramite,
            fechaRecepcion: demanda.fechaRecepcion,
            referencia: demanda.referencia,
            promovente: demanda.promovente,
            demandado: demanda.demandado
        });

    },

    guardar(clave, datos) {

        sessionStorage.setItem(
            clave,
            JSON.stringify(datos)
        );

    },

    leer(clave) {

        try {

            return JSON.parse(
                sessionStorage.getItem(clave)
            );

        } catch (error) {

            return null;

        }

    },

    mensaje(texto, tipo = 'error') {

        const elemento =
            document.getElementById('mensaje-final');

        if (!elemento) return;

        elemento.textContent = texto;

        elemento.className =
            'ofi-flujo-mensaje ofi-flujo-' + tipo;

        elemento.hidden = false;

    },

    ocultarMensaje() {

        const elemento =
            document.getElementById('mensaje-final');

        if (elemento) {
            elemento.hidden = true;
        }

    },

    invalidarRevision() {

        sessionStorage.removeItem(
            'oficialia_revision_confirmada'
        );

        sessionStorage.removeItem(
            'oficialia_improcedencia_borrador'
        );

    },

    async iniciarTramite(revisionObligatoria = false) {

        const sesion =
            await FlujoOficialia.iniciar();

        if (!sesion) return null;

        const demanda = this.leer(
            'oficialia_demanda_borrador'
        );

        if (!demanda ||
            Number(demanda.idJuzgado) !==
            Number(sesion.idJuzgado)) {

            location.replace(
                'datos-demanda.html'
            );

            return null;

        }

        const decision = this.leer(
            'oficialia_duplicidad_decision'
        );

        if (decision === 'BLOQUEADO') {

            location.replace(
                'duplicidad-bloqueo.html'
            );

            return null;

        }

        if (decision !== 'AUTORIZADO') {

            location.replace(
                'revision-coincidencias.html'
            );

            return null;

        }

        if (revisionObligatoria) {

            const revision = this.leer(
                'oficialia_revision_confirmada'
            );

            if (revision !== this.firma(demanda)) {

                location.replace(
                    'revision-solicitud.html'
                );

                return null;

            }

        }

        return demanda;

    },

    guardarSeleccion(demanda, archivos) {

        // Solo se conservan los nombres y tamaños.
        // Los PDF no se almacenan en el navegador
        // de manera permanente.

        this.guardar(
            'oficialia_documentos_seleccionados',
            {
                firma: this.firma(demanda),

                documentos: archivos.map(archivo => ({
                    nombre: archivo.name,
                    tamano: archivo.size
                }))
            }
        );

    },

    leerSeleccion(demanda) {

        const seleccion = this.leer(
            'oficialia_documentos_seleccionados'
        );

        if (!seleccion ||
            seleccion.firma !== this.firma(demanda)) {

            return null;

        }

        return seleccion.documentos;

    },

    async consultarExpedientes() {

        const respuesta = await fetch(
            '../../api/oficialia/mesas-oficio?accion=expedientes',
            {
                credentials: 'same-origin',
                cache: 'no-store',
                headers: {
                    'Accept': 'application/json'
                }
            }
        );

        if (respuesta.status === 401) {

            FlujoOficialia.limpiar();

            location.replace('../../index.html');

            throw new Error(
                'La sesión ha expirado.'
            );

        }

        const datos = await respuesta.json();

        if (!respuesta.ok || !datos.ok) {

            throw new Error(
                datos.mensaje ||
                'No fue posible consultar los expedientes.'
            );

        }

        if (!Array.isArray(datos.expedientes)) {

            throw new Error(
                'La lista de expedientes no es válida.'
            );

        }

        return datos.expedientes.filter(item =>

            item.activo !== false && item.activo !== 0 && item.activo !== "0" &&
            Number(item.idExpediente) > 0 &&
            item.estatus !== 'IMPROCEDENTE'

        );

    },

    enlace(pagina, expediente) {
        if (!expediente || !expediente.folio) {
            throw new Error('El expediente no tiene folio confirmado.');
        }
        return pagina + '?folio=' + encodeURIComponent(expediente.folio);
    },

    async recuperarConfirmado() {
        const folio = new URLSearchParams(location.search).get('folio');
        const resultado = this.leer('oficialia_resultado_registro');
        const buscado = folio || resultado?.folio;
        if (!buscado) throw new Error('Selecciona un expediente desde la bandeja.');
        const lista = await this.consultarExpedientes();
        const expediente = lista.find(item => String(item.folio) === String(buscado));
        if (!expediente) throw new Error('No se encontró el expediente activo en tu juzgado.');
        return expediente;
    },

    activarExpedientes() {

        document.querySelectorAll('.ofi-nav a')
            .forEach(enlace => {

                enlace.removeAttribute('aria-current');

                if (
                    enlace.getAttribute('href') ===
                    'expedientes.html'
                ) {

                    enlace.setAttribute(
                        'aria-current',
                        'page'
                    );

                    enlace.href =
                        'bandeja-expedientes.html';

                }

            });

        const breadcrumb = document.querySelector(
            '.ofi-breadcrumb span:last-child'
        );

        if (breadcrumb) {

            breadcrumb.textContent = 'Expedientes';

        }

    },

    llenar(id, valor) {

        const elemento = document.getElementById(id);

        if (!elemento) return;

        if (id === 'fecha' && valor) {

            const fecha = String(valor).trim();

            const partes = fecha.match(
                /^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2}):(\d{2}))?/
            );

            if (partes) {

                elemento.value =
                    `${partes[3]}/${partes[2]}/${partes[1]}` +
                    (partes[4]
                        ? ` - ${partes[4]}:${partes[5]}`
                        : '');

            } else {

                elemento.value = fecha;

            }

        } else {

            elemento.value = valor || '';

        }

    },

    textoSeguro(valor) {

        return String(valor ?? '').replace(
            /[&<>"']/g,
            caracter => ({
                '&': '&amp;',
                '<': '&lt;',
                '>': '&gt;',
                '"': '&quot;',
                "'": '&#39;'
            }[caracter])
        );

    }

};