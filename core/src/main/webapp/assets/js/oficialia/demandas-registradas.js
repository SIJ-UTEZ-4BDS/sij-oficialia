'use strict';

(() => {
    const el = id => document.getElementById(id);
    let demandas = [], puedeArchivar = false, cargando = false;
    const texto = valor => valor == null || valor === '' ? '—' : String(valor);
    const normal = valor => String(valor ?? '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
    function fecha(valor) {
        const m = String(valor ?? '').match(/^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2}):(\d{2}))?/);
        return m ? `${m[3]}/${m[2]}/${m[1]}${m[4] ? ' ' + m[4] + ':' + m[5] : ''}` : texto(valor);
    }
    function estado(d) { return d.activo === false ? `${texto(d.estatus)} (archivada)` : texto(d.estatus); }
    function opciones(id, valores, etiqueta) {
        const select = el(id), anterior = select.value;
        const unicos = [...new Set(valores.filter(Boolean))].sort((a,b)=>a.localeCompare(b,'es'));
        select.replaceChildren(new Option(etiqueta,''), ...unicos.map(v=>new Option(v,v)));
        if (unicos.includes(anterior)) select.value = anterior;
    }
    function mostrarDetalle(d) {
        const dl = el('detalle-campos'); dl.replaceChildren();
        const campos = [['Folio',d.folio],['Expediente',d.numeroExpediente],['Materia',d.materia],['Juzgado',d.juzgado],
            ['Mesa',d.mesa],['Capturista',d.capturista],['Tipo de trámite',d.tipoTramite],['Fecha de recepción',fecha(d.fechaRecepcion)],
            ['Fecha de radicación',fecha(d.fechaRadicacion)],['Fecha de finalización',fecha(d.fechaFinalizacion)],['Estado',estado(d)],['Denuncia anónima',d.denunciaAnonima?'Sí':'No'],
            ['Motivo de improcedencia',d.motivoImprocedencia]];
        for (const [nombre, valor] of campos) {
            const dt=document.createElement('dt'), dd=document.createElement('dd');
            dt.textContent=nombre; dd.textContent=texto(valor); dl.append(dt,dd);
        }
        const enlace = el('ver-expediente');
        const disponible = d.activo !== false && Number(d.idExpediente)>0 && !!d.folio;
        enlace.hidden = !disponible; enlace.style.display = disponible ? '' : 'none';
        if(disponible) enlace.href = RegistroFinal.enlace('detalle-expediente.html',d); else enlace.removeAttribute('href');
        el('detalle').showModal();
    }
    function render() {
        const q=normal(el('buscar').value), materia=el('materia').value, filtro=el('estado').value;
        const visibles=demandas.filter(d => (!materia || d.materia===materia) && (!filtro || estado(d)===filtro) &&
            normal([d.folio,d.numeroExpediente,d.materia,d.capturista,d.mesa,d.estatus,d.tipoTramite].join(' ')).includes(q));
        const tbody=el('tabla-demandas'); tbody.replaceChildren();
        el('conteo').textContent=`${visibles.length} de ${demandas.length} demandas`;
        if(!visibles.length){const c=tbody.insertRow().insertCell();c.colSpan=7;c.textContent='No hay demandas que coincidan con la consulta.';return;}
        for(const d of visibles){
            const row=tbody.insertRow();
            for(const valor of [d.folio,fecha(d.fechaRecepcion),d.materia,d.numeroExpediente || 'Sin expediente',estado(d),d.mesa]) row.insertCell().textContent=texto(valor);
            const b=document.createElement('button'); b.type='button'; b.className='ofi-button'; b.textContent='Ver detalle'; b.addEventListener('click',()=>mostrarDetalle(d)); row.insertCell().append(b);
        }
    }
    async function cargar(){
        if(cargando)return; cargando=true; el('actualizar').disabled=true; RegistroFinal.ocultarMensaje();
        try{
            const url='../../api/oficialia/mesas-oficio?accion=demandas&incluirArchivados='+String(puedeArchivar && el('archivadas').checked);
            const respuesta=await fetch(url,{credentials:'same-origin',cache:'no-store',headers:{Accept:'application/json'}});
            if(respuesta.status===401){location.replace('../../index.html');return;}
            const data=await respuesta.json();
            if(!respuesta.ok || !data.ok || !Array.isArray(data.demandas))throw new Error(data.mensaje||'No se pudieron consultar las demandas.');
            demandas=data.demandas; opciones('materia',demandas.map(d=>d.materia),'Todas'); opciones('estado',demandas.map(estado),'Todos'); render();
        }catch(e){demandas=[];render();RegistroFinal.mensaje(e.message);}
        finally{cargando=false;el('actualizar').disabled=false;}
    }
    async function iniciar(){
        try{
            const sesion=await FlujoOficialia.iniciar(); if(!sesion)return;
            if(!['ADMIN_OFICIALIA','OPERADOR_OFICIALIA','SUPER_ADMIN'].includes(sesion.rol))throw new Error('No tienes permiso de consultar demandas.');
            puedeArchivar=['ADMIN_OFICIALIA','SUPER_ADMIN'].includes(sesion.rol);
            el('archivo-contenedor').hidden=!puedeArchivar;el('archivo-contenedor').style.display=puedeArchivar?'flex':'none';
            document.querySelectorAll('.ofi-nav a').forEach(a=>a.removeAttribute('aria-current'));
            document.querySelector('.ofi-nav a[href="demandas-registradas.html"]')?.setAttribute('aria-current','page');
            el('buscar').addEventListener('input',render);el('materia').addEventListener('change',render);el('estado').addEventListener('change',render);
            el('archivadas').addEventListener('change',cargar);el('actualizar').addEventListener('click',cargar);
            el('cerrar-detalle').addEventListener('click',()=>el('detalle').close());
            await cargar();
        }catch(e){RegistroFinal.mensaje(e.message);}
    }
    iniciar();
})();
