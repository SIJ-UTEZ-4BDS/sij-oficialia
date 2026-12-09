"use strict";

// CLAVES DEL REGISTRO

const FlujoOficialia = {

    claves: [
        'oficialia_promovente_borrador',
        'oficialia_demandado_borrador',
        'oficialia_demanda_borrador',
        'oficialia_coincidencias_borrador',
        'oficialia_duplicidad_decision',
        'oficialia_duplicidad_confirmada',
        'oficialia_parte1_validada',
        'ofiModalidad',
        'ofiDenunciaAnonima'
    ],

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

    limpiar() {
        this.claves.forEach(clave => {
            sessionStorage.removeItem(clave);
        });
    },

    protegerFolio(folio) {

        const valor = String(folio || '');

        if (valor.length < 8) {
            return '***';
        }

        return valor.slice(0, 4)
            + '-***-'
            + valor.slice(-3);
    },

    async consultarDuplicidad(accion, consulta, extras = {}) {

        const respuesta = await fetch(
            '../../api/oficialia/duplicidad',
            {
                method: 'POST',
                credentials: 'same-origin',
                cache: 'no-store',
                headers: {
                    'Content-Type':
                        'application/x-www-form-urlencoded;charset=UTF-8',
                    'Accept': 'application/json'
                },
                body: new URLSearchParams({
                    ...consulta,
                    accion,
                    ...extras
                })
            }
        );

        if (respuesta.status === 401) {
            this.limpiar();
            location.replace('../../index.html');
            throw new Error('La sesión ha expirado.');
        }

        const datos = await respuesta.json();

        if (!respuesta.ok || !datos.ok) {
            throw new Error(
                datos.mensaje ||
                'No fue posible consultar duplicidades.'
            );
        }

        return datos;
    },

    prepararConsulta(demanda) {

        return {
            nombrePromovente:
                demanda.promovente?.nombreCompleto || '',

            curpRfcPromovente:
                demanda.promovente?.curpRfc || '',

            nombreDemandado:
                demanda.demandado?.nombreCompleto || '',

            curpRfcDemandado:
                demanda.demandado?.curpRfc || '',

            idMateria:
            demanda.idMateria,

            descripcion:
                demanda.referencia || ''
        };
    },

    mostrarMensaje(id, mensaje, tipo = 'error') {

        const elemento = document.getElementById(id);

        elemento.textContent = mensaje;

        elemento.className =
            'ofi-flujo-mensaje ofi-flujo-' + tipo;

        elemento.hidden = false;
    },

    // MENU LATERAL Y BARRA SUPERIOR

    crearLayout() {

        const sidebar = document.getElementById(
            'ofi-sidebar-contenedor'
        );

        const topbar = document.getElementById(
            'ofi-topbar-contenedor'
        );

        sidebar.innerHTML = `

            <aside class="ofi-sidebar"
                   aria-label="Menú de Oficialía">

                <img class="ofi-logo"
                     src="../../assets/img/logo-morelos.png"
                     alt="Gobierno del Estado de Morelos">

                <p class="ofi-section-label">OFICIALÍA</p>

                <nav class="ofi-nav">

                    <a href="nueva-demanda.html"
                       aria-current="page">

                        <i class="bi bi-house-door"></i>
                        Demandas

                    </a>

                    <a href="demandas-registradas.html">
                        <i class="bi bi-journal-text"></i> Demandas registradas
                    </a>
                    <a href="bandeja-expedientes.html">

                        <i class="bi bi-people"></i>
                        Expedientes

                    </a>

                    <a href="mesas-primera-instancia.html">

                        <i class="bi bi-bank"></i>
                        Mesas

                    </a>

                    <a href="#segunda-instancia"
                       id="seg-instancia">

                        <i class="bi bi-link-45deg"></i>
                        Segunda instancia

                    </a>

                </nav>

                <div class="ofi-sidebar-footer">

                    <div class="ofi-secure-session">

                        <i class="bi bi-circle-fill"></i>
                        Sesión institucional segura

                    </div>

                    <div class="ofi-user">

                        <i class="bi bi-person"></i>

                        <div class="ofi-user-info">

                            <strong id="ofi-usuario">
                                Verificando sesión...
                            </strong>

                            <small id="ofi-rol"></small>

                        </div>

                    </div>

                    <a class="ofi-profile"
                       href="perfil.html">

                        Mi perfil

                    </a>

                    <a class="ofi-logout"
                       id="btn-cerrar-sesion"
                       href="../../api/auth/logout">

                        Cerrar sesión

                    </a>

                </div>

            </aside>
        `;

        topbar.innerHTML = `

            <header class="ofi-topbar">

                <div class="ofi-breadcrumb">

                    <a href="panel.html">
                        Sistema de gestión judicial
                    </a>

                    <span>/</span>

                    <span>Demandas</span>

                </div>

                <div class="ofi-right">

                    <span>Acceso restringido</span>

                    <i class="bi bi-bell"></i>

                    <span>MX</span>

                </div>

            </header>
        `;

        document.getElementById('btn-cerrar-sesion')
            .addEventListener('click', () => {
                this.limpiar();
            });

        document.getElementById('seg-instancia')
            .addEventListener('click', evento => {

                evento.preventDefault();

                alert(
                    'El módulo de segunda instancia aún no está disponible.'
                );
            });
    },

    // VERIFICAR SESION

    async iniciar() {

        this.crearLayout();

        const respuesta = await fetch(
            '../../api/auth/session',
            {
                credentials: 'same-origin',
                cache: 'no-store'
            }
        );

        if (respuesta.status === 401) {

            this.limpiar();

            location.replace('../../index.html');

            return null;
        }

        if (!respuesta.ok) {
            throw new Error(
                'No fue posible verificar la sesión.'
            );
        }

        const sesion = await respuesta.json();

        if (!sesion.ok) {

            this.limpiar();

            location.replace('../../index.html');

            return null;
        }

        document.getElementById('ofi-usuario').textContent =
            sesion.nombreCompleto || 'Usuario institucional';

        document.getElementById('ofi-rol').textContent =
            sesion.rol || '';

        return sesion;
    }
};