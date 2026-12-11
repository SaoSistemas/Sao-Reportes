let modoActual = 'anual';

const MESES = ['Ene','Feb','Mar','Abr','May','Jun','Jul','Ago','Sep','Oct','Nov','Dic'];
let ordenColumna = 'LOCAL';   // 'LOCAL' | 'TOTAL' | texto de un período
let ordenDir = 'asc';
let ultimaMatriz = null;
let usuarioActual = null; // Usuario con sesión abierta (los datos vienen del servidor)
let cacheOrdenes = null;  // Caché local para evitar consultas repetidas al servidor

const MENSAJE_INICIAL = { quien: 'bot', texto: '¡Hola! Soy el asistente analítico de SÃO. ¿Qué dato querés consultar hoy?' };
let historialChatGlobal = [MENSAJE_INICIAL];

const TODOS_LOS_LOCALES = [
    'Abasto', 'Aldrey', 'Alem', 'Alfar', 'Belgrano', 'Chauvin',
    'Constitucion', 'Diagonal', 'Edison', 'Gonnet', 'Las Palmeras',
    'Tienda Leon', 'Madero', 'Olavarria', 'Palmas del Pilar', 'Paso',
    'Peatonal', 'Pinamar', 'Houssay', 'Ruta 9', 'San Isidro',
    'Villa Devoto', 'Villa Urquiza'
];

// Configuración de fechas dinámicas basadas en el día actual (zona horaria de Argentina)
const hoyStr = new Date().toLocaleDateString('en-CA', { timeZone: 'America/Argentina/Buenos_Aires' });
let configAjustes = {
    fechaInicio: hoyStr.slice(0, 8) + '01',
    fechaFin: hoyStr,
    localesVisibles: [...TODOS_LOS_LOCALES]
};

const esc = s => String(s).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c] || c));
const fechaCorta = iso => iso ? iso.split('-').reverse().join('/') : '';
const fmt = (n, dec = 2) => Number(n || 0).toLocaleString('es-AR', {minimumFractionDigits: dec, maximumFractionDigits: dec});

// ---------- Saludo con el nombre del usuario ----------
const nombreUsuario = () => {
    const n = usuarioActual?.username || (usuarioActual?.email || '').split('@')[0] || 'equipo';
    return n.charAt(0).toUpperCase() + n.slice(1);
};
const tituloDashboard = () => `Buen día, ${nombreUsuario()}`;

// ---------- Utilidades de sesión ----------
async function api(url, opciones = {}) {
    const res = await fetch(url, opciones);
    if (res.status === 401 && usuarioActual) {
        cerrarSesionUI();
        throw new Error('Tu sesión venció. Ingresá de nuevo.');
    }
    return res;
}

function mostrarErrorLogin(texto) {
    const alertaError = document.getElementById('loginErrorAlert');
    if (alertaError) {
        alertaError.textContent = texto;
        alertaError.classList.remove('d-none');
    } else {
        mostrarModalSao(texto);
    }
}

function ocultarErrorLogin() {
    document.getElementById('loginErrorAlert')?.classList.add('d-none');
}

// Entra al sistema sin recargar la página, seteando los valores reales en los inputs de fechas
function mostrarApp(data) {
    usuarioActual = data;
    cacheOrdenes = null; // Limpiar caché al iniciar sesión
    document.getElementById('tituloVista').textContent = tituloDashboard();
    document.getElementById('vista-login').classList.add('d-none');
    document.getElementById('appWrapper').classList.remove('d-none');
    document.getElementById('menuPersonalLi')?.classList.toggle('d-none', !data.esAdmin);
    // "Actualizar datos" (sincronizar con Toteat) es solo para administradores
    document.getElementById('btnSync')?.classList.toggle('d-none', !data.esAdmin);

    // Sincronizar inputs de fecha en las distintas vistas con el mes en curso
    ['fechaInicio', 'ivaDesde', 'resDesde', 'dashDesde'].forEach(id => {
        const el = document.getElementById(id);
        if (el) el.value = configAjustes.fechaInicio;
    });
    ['fechaFin', 'ivaHasta', 'resHasta', 'dashHasta'].forEach(id => {
        const el = document.getElementById(id);
        if (el) el.value = configAjustes.fechaFin;
    });

    // Mostrar nombre o email del usuario en el botón superior
    const badgeUsuario = document.getElementById('nombreUsuarioBadge');
    if (badgeUsuario) {
        badgeUsuario.textContent = data.username || data.email || 'Mi Perfil';
    }

    configAjustes.localesVisibles = data.esAdmin ? [...TODOS_LOS_LOCALES] : [...data.localesPermitidos];
    renderizarChecklistLocales(data.localesPermitidos || TODOS_LOS_LOCALES);
    cargarKpis();
}

function cerrarSesionUI() {
    usuarioActual = null;
    cacheOrdenes = null;
    historialChatGlobal = [MENSAJE_INICIAL];
    document.getElementById('appWrapper').classList.add('d-none');
    document.getElementById('vista-login').classList.remove('d-none');
    const inputEmail = document.getElementById('loginEmail');
    const inputPass = document.getElementById('loginPass');
    if (inputEmail) inputEmail.value = '';
    if (inputPass) inputPass.value = '';
}

async function cerrarSesion() {
    try { await fetch('/api/auth/logout', { method: 'POST' }); } catch (e) { console.error(e); }
    cerrarSesionUI();
}

window.onload = async () => {
    document.querySelectorAll('.table-responsive').forEach(iniciarScrollSuperior);
    try {
        const r = await fetch('/api/auth/me');
        if (r.ok) mostrarApp(await r.json());
    } catch (e) { console.error(e); }
};

function mostrarModalSao(mensaje) {
    const cuerpoModal = document.getElementById('saoModalBody');
    if (cuerpoModal) cuerpoModal.textContent = mensaje;
    const modalEl = document.getElementById('saoModal');
    if (modalEl && window.bootstrap) {
        new bootstrap.Modal(modalEl).show();
    } else {
        alert(mensaje);
    }
}

// ---------- LOGIN CON GOOGLE ----------
async function manejarLoginGoogle(response) {
    ocultarErrorLogin();
    try {
        const res = await fetch('/api/auth/google', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ credential: response.credential })
        });

        const data = await res.json();
        if (!res.ok) {
            mostrarErrorLogin(data.error || 'Este correo no se encuentra registrado.');
            return;
        }
        mostrarApp(data);
    } catch (e) {
        console.error(e);
        mostrarErrorLogin('Error al procesar la autenticación con Google.');
    }
}

// ---------- LOGIN TRADICIONAL (Email / Pass) ----------
async function realizarLogin() {
    const email = document.getElementById('loginEmail').value.trim();
    const pass = document.getElementById('loginPass').value.trim();
    ocultarErrorLogin();

    if (!email || !pass) {
        mostrarErrorLogin('Por favor ingresá tu correo y contraseña.');
        return;
    }

    try {
        const res = await fetch('/api/auth/login', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ email: email, password: pass })
        });

        const data = await res.json();
        if (!res.ok) {
            mostrarErrorLogin(data.error || 'Correo o contraseña inválidos.');
            return;
        }
        document.getElementById('loginPass').value = '';
        mostrarApp(data);
    } catch (e) {
        console.error(e);
        mostrarErrorLogin('Error de conexión con el servidor de autenticación.');
    }
}

async function obtenerOrdenesSeguras() {
    if (cacheOrdenes) return cacheOrdenes;
    const res = await api('/api/ordenes');
    if (!res.ok) throw new Error('Error al obtener órdenes del servidor');
    cacheOrdenes = await res.json();
    return cacheOrdenes;
}

function mostrarFeedbackMatriz(estado) {
    let contenedorFeedback = document.getElementById('feedbackMatriz');
    if (!contenedorFeedback) {
        const selectOrden = document.getElementById('ordenSelect');
        if (selectOrden && selectOrden.parentElement) {
            contenedorFeedback = document.createElement('span');
            contenedorFeedback.id = 'feedbackMatriz';
            contenedorFeedback.className = 'ms-2 small fw-bold';
            selectOrden.parentElement.appendChild(contenedorFeedback);
        }
    }
    if (!contenedorFeedback) return;

    if (estado === 'cargando') {
        contenedorFeedback.innerHTML = `
            <span class="text-warning d-inline-flex align-items-center gap-1">
                <span class="spinner-border spinner-border-sm" role="status" aria-hidden="true"></span>
                <span>Actualizando...</span>
            </span>`;
    } else if (estado === 'exito') {
        contenedorFeedback.innerHTML = `
            <span class="text-success d-inline-flex align-items-center gap-1">
                <i class="bi bi-check-circle-fill"></i> <span>¡Listo!</span>
            </span>`;
        setTimeout(() => { if (contenedorFeedback) contenedorFeedback.innerHTML = ''; }, 1000);
    } else {
        contenedorFeedback.innerHTML = '';
    }
}

function renderizarChecklistLocales(localesExtra = []) {
    const contenedor = document.getElementById('localesChecklist');
    if (!contenedor) return;

    const listaDisponibles = (!usuarioActual || usuarioActual.esAdmin)
        ? [...new Set([...TODOS_LOS_LOCALES, ...localesExtra])].sort()
        : [...usuarioActual.localesPermitidos].sort();

    contenedor.innerHTML = `
        <div class="w-100 mb-2 d-flex gap-2">
            <button type="button" class="btn btn-sm btn-outline-secondary" onclick="toggleTodosLocales(true)">Marcar todos</button>
            <button type="button" class="btn btn-sm btn-outline-secondary" onclick="toggleTodosLocales(false)">Desmarcar todos</button>
        </div>
    ` + listaDisponibles.map((local, idx) => {
        const checked = configAjustes.localesVisibles.includes(local) ? 'checked' : '';
        return `
            <div class="list-group-item d-flex justify-content-between align-items-center">
                ${esc(local)} <input class="form-check-input mt-0" type="checkbox" id="loc_${idx}" value="${esc(local)}" ${checked}>
            </div>
        `;
    }).join('');
}

function toggleTodosLocales(estado) {
    document.querySelectorAll('#localesChecklist input[type="checkbox"]').forEach(cb => {
        cb.checked = estado;
    });
}

const TITULOS_VISTAS = { dashboard: 'Buen día, equipo', matriz: 'Matriz analítica', iva: 'Reporte de IVA', resumen: 'Resumen de ventas', chat: 'Asistente SÃO', personal: 'Gestión de Personal', analisis: 'Análisis de ventas' };
function cambiarVista(vista, elemento) {
    document.querySelectorAll('.vista-seccion').forEach(v => v.classList.add('d-none'));
    document.getElementById(`vista-${vista}`)?.classList.remove('d-none');
    document.querySelectorAll('#sidebarNav .nav-link').forEach(l => l.classList.remove('active'));
    elemento?.classList.add('active');
    document.getElementById('tituloVista').textContent =
        vista === 'dashboard' ? tituloDashboard() : (TITULOS_VISTAS[vista] || 'Panel SÃO');

    if (vista === 'matriz') cargarReporteMatriz();
    if (vista === 'iva') cargarReporteIva();
    if (vista === 'resumen') cargarResumenVentas();
    if (vista === 'dashboard') cargarKpis();
    if (vista === 'chat') sincronizarHistorialChats();
    if (vista === 'personal') cargarTablaPersonal();
    if (vista === 'analisis') cargarAnalisis();
}

// ---------- REFRESCAR LA PANTALLA ACTIVA (para todos los usuarios) ----------
async function refrescarPantalla() {
    const btn = document.getElementById('btnRefrescar');
    const original = btn ? btn.innerHTML : '';
    if (btn) {
        btn.disabled = true;
        btn.innerHTML = '<span class="spinner-border spinner-border-sm"></span> Refrescando…';
    }
    try {
        cacheOrdenes = null;
        const activa = document.querySelector('.vista-seccion:not(.d-none)')?.id.replace('vista-', '');
        const cargadores = {
            dashboard: cargarKpis, matriz: cargarReporteMatriz, iva: cargarReporteIva,
            resumen: cargarResumenVentas, analisis: cargarAnalisis, personal: cargarTablaPersonal
        };
        await cargadores[activa]?.();
    } catch (e) {
        console.error(e);
    } finally {
        if (btn) {
            btn.disabled = false;
            btn.innerHTML = original;
        }
    }
}

function cambiarPeriodoToteat(periodo, btn) {
    document.querySelectorAll('.toteat-tab').forEach(b => b.classList.remove('active'));
    btn.classList.add('active');

    const matrizContainer = document.getElementById('contenedorMatriz');
    const ajustesContainer = document.getElementById('contenedorAjustes');

    if (periodo === 'ajustes') {
        matrizContainer.classList.add('d-none');
        ajustesContainer.classList.remove('d-none');
        return;
    } else {
        matrizContainer.classList.remove('d-none');
        ajustesContainer.classList.add('d-none');
    }

    modoActual = periodo;
    // el orden elegido se conserva; si esa columna ya no existe se ordena por Total (ver renderizarTablaMatriz)
    cargarReporteMatriz();
}

// ---------- ORDEN DE LA MATRIZ ----------
function cambiarOrdenMatriz(selectEl) {
    const v = selectEl.value;
    if (v === 'personalizado') return;
    if (v === 'alfabetico') { ordenColumna = 'LOCAL'; ordenDir = 'asc'; }
    else { ordenColumna = 'TOTAL'; ordenDir = v === 'mayor-menor' ? 'desc' : 'asc'; }
    cargarReporteMatriz();
}

function ordenarPorColumna(col) {
    if (ordenColumna === col) ordenDir = ordenDir === 'desc' ? 'asc' : 'desc';
    else { ordenColumna = col; ordenDir = col === 'LOCAL' ? 'asc' : 'desc'; }
    cargarReporteMatriz();
}

function aplicarAjustes() {
    const fInicio = document.getElementById('fechaInicio').value;
    const fFin = document.getElementById('fechaFin').value;

    if (!fInicio || !fFin) {
        mostrarModalSao('Por favor selecciona un rango de fechas válido.');
        return;
    }
    if (fInicio > fFin) {
        mostrarModalSao('La fecha de inicio no puede ser posterior a la fecha final.');
        return;
    }

    configAjustes.fechaInicio = fInicio;
    configAjustes.fechaFin = fFin;
    const dd = document.getElementById('dashDesde'), dh = document.getElementById('dashHasta');
    if (dd) dd.value = fInicio;
    if (dh) dh.value = fFin;

    const checkboxes = document.querySelectorAll('#localesChecklist input[type="checkbox"]');
    configAjustes.localesVisibles = Array.from(checkboxes)
        .filter(cb => cb.checked)
        .map(cb => cb.value);

    mostrarModalSao('¡Ajustes aplicados con éxito! Actualizando matriz analítica...');
    cambiarPeriodoToteat('anual', document.querySelectorAll('.toteat-tab')[0]);
    cargarKpis();
}

// ---------- DASHBOARD ----------
const dashCharts = {};
const PALETA_DASH = ['#44a8af', '#e36a18', '#e8a817', '#2c7a80', '#f2a56b', '#8fd0d4', '#b9a89a'];

// Mismo criterio de canales que la pantalla de Análisis
function canalDe(o) {
    if (o.origenApp) return o.origenApp;
    const m = String(o.mesa || '').toUpperCase();
    if (m === 'SALON') return 'Salón';
    if (m === 'TAKE') return 'Take Away';
    if (m === 'VIRTUAL') return 'Mostrador';
    return 'Otros';
}

function dibujarGraficosDashboard(ordenes) {
    const porDia = new Map(), porLocal = new Map(), porCanal = new Map();
    ordenes.forEach(o => {
        const t = Number(o.total || 0);
        const dia = o.fechaTurno || o.fechaHora.substring(0, 10);
        const canal = canalDe(o);
        porDia.set(dia, (porDia.get(dia) || 0) + t);
        porLocal.set(o.localNombre, (porLocal.get(o.localNombre) || 0) + t);
        porCanal.set(canal, (porCanal.get(canal) || 0) + t);
    });
    const dibujar = (id, cfg) => {
        dashCharts[id]?.destroy();
        const c = document.getElementById(id);
        if (c) dashCharts[id] = new Chart(c, cfg);
    };

    const dias = [...porDia.keys()].sort();
    dibujar('chDashDiaria', {
        type: 'line',
        data: {
            labels: dias.map(d => d.slice(8) + '/' + d.slice(5, 7)),
            datasets: [{ label: 'Venta', data: dias.map(d => porDia.get(d)), borderColor: '#e36a18',
                backgroundColor: 'rgba(227,106,24,.12)', fill: true, tension: .3 }]
        },
        options: {
            maintainAspectRatio: false, plugins: { legend: { display: false } },
            scales: { y: { beginAtZero: true, ticks: { callback: v => '$ ' + fmt(v, 0) } } }
        }
    });

    const canales = [...porCanal.entries()].sort((a, b) => b[1] - a[1]);
    dibujar('chDashCanal', {
        type: 'doughnut',
        data: {
            labels: canales.map(c => c[0]),
            datasets: [{ data: canales.map(c => Math.max(0, c[1])), backgroundColor: PALETA_DASH, borderWidth: 2 }]
        },
        options: { maintainAspectRatio: false, plugins: { legend: { position: 'bottom' } } }
    });

    const locales = [...porLocal.entries()].sort((a, b) => b[1] - a[1]);
    const wrap = document.getElementById('chDashLocalesWrap');
    if (wrap) wrap.style.height = Math.max(240, locales.length * 28) + 'px';
    dibujar('chDashLocales', {
        type: 'bar',
        data: {
            labels: locales.map(l => l[0]),
            datasets: [{ data: locales.map(l => l[1]), backgroundColor: '#44a8af' }]
        },
        options: {
            indexAxis: 'y', maintainAspectRatio: false, plugins: { legend: { display: false } },
            scales: { x: { ticks: { callback: v => '$ ' + fmt(v, 0) } } }
        }
    });
}

async function cargarKpis() {
    if (!usuarioActual) return;
    try {
        const desde = document.getElementById('dashDesde')?.value || configAjustes.fechaInicio;
        const hasta = document.getElementById('dashHasta')?.value || configAjustes.fechaFin;
        if (desde > hasta) {
            mostrarModalSao('La fecha de inicio no puede ser posterior a la fecha final.');
            return;
        }
        document.querySelectorAll('.dash-rango').forEach(e => {
            e.textContent = '· ' + fechaCorta(desde) + ' al ' + fechaCorta(hasta);
        });

        const ordenes = await obtenerOrdenesSeguras();

        const ordenesEnRango = ordenes.filter(o => {
            if (!o.fechaHora || o.consumoPersonal) return false;
            const fechaOrd = o.fechaTurno || o.fechaHora.substring(0, 10);
            return fechaOrd >= desde &&
                fechaOrd <= hasta &&
                configAjustes.localesVisibles.includes(o.localNombre);
        });

        const total = ordenesEnRango.reduce((a, o) => a + Number(o.total || 0), 0);
        document.getElementById('kpiTotalVentas').textContent = '$ ' + fmt(total, 2);
        document.getElementById('kpiTotalTickets').textContent = fmt(ordenesEnRango.reduce((a, o) => a + Number(o.cuentaOrden ?? 1), 0), 0);
        document.getElementById('kpiLocales').textContent = fmt(new Set(ordenesEnRango.map(o => o.localNombre)).size, 0);

        dibujarGraficosDashboard(ordenesEnRango);
    } catch (e) {
        console.error('No se pudieron cargar los KPIs', e);
    }
}

// ---------- MATRIZ ----------
async function cargarReporteMatriz() {
    if (!usuarioActual) return;
    mostrarFeedbackMatriz('cargando');
    const metrica = document.getElementById('metricaSelect').value;

    try {
        const todasLasOrdenes = await obtenerOrdenesSeguras();

        const ordenesEnRango = todasLasOrdenes.filter(o => {
            if (!o.fechaHora || o.consumoPersonal) return false;
            const fechaOrden = o.fechaTurno || o.fechaHora.substring(0, 10);
            return fechaOrden >= configAjustes.fechaInicio && fechaOrden <= configAjustes.fechaFin;
        });

        const ordenesFiltradas = ordenesEnRango.filter(o => configAjustes.localesVisibles.includes(o.localNombre));
        const dataProcesada = construirMatrizDinamica(ordenesFiltradas, metrica);

        renderizarTablaMatriz(dataProcesada, metrica);
        mostrarFeedbackMatriz('exito');
    } catch (e) {
        console.error(e);
        mostrarFeedbackMatriz('error');
        document.getElementById('tableBody').innerHTML =
            '<tr><td colspan="10" class="empty">No pudimos cargar los datos para este rango.</td></tr>';
    }
}

function construirMatrizDinamica(ordenes, metrica) {
    const mapa = new Map();

    ordenes.forEach(o => {
        let periodoKey = '', sortKey = '';
        const fecha = new Date(o.fechaTurno ? o.fechaTurno + 'T00:00:00' : o.fechaHora.replace(' ', 'T'));

        if (modoActual === 'anual') {
            const anio = fecha.getFullYear();
            periodoKey = String(anio);
            sortKey = anio;
        } else if (modoActual === 'mensual') {
            const mesIdx = fecha.getMonth();
            const anio = fecha.getFullYear();
            periodoKey = `${MESES[mesIdx]} ${anio}`;
            sortKey = anio * 100 + (mesIdx + 1);
        } else if (modoActual === 'semanal') {
            const onejan = new Date(fecha.getFullYear(), 0, 1);
            const week = Math.ceil((((fecha - onejan) / 86400000) + onejan.getDay() + 1) / 7);
            const anio = fecha.getFullYear();
            periodoKey = `W${String(week).padStart(2, '0')} ${anio}`;
            sortKey = anio * 100 + week;
        } else if (modoActual === 'diario') {
            const dia = String(fecha.getDate()).padStart(2, '0');
            const mes = String(fecha.getMonth() + 1).padStart(2, '0');
            periodoKey = `${dia}/${mes}/${fecha.getFullYear()}`;
            sortKey = fecha.getTime();
        }

        const clave = o.localNombre + '|' + periodoKey;
        let r = mapa.get(clave);
        if (!r) {
            r = { localNombre: o.localNombre, periodo: periodoKey, sortKey, venta: 0, impuesto: 0, ordenes: 0 };
            mapa.set(clave, r);
        }
        r.venta += Number(o.total || 0);
        r.impuesto += Number(o.impuesto || 0);
        r.ordenes += Number(o.cuentaOrden ?? 1);
    });

    return [...mapa.values()].map(r => {
        let valor = 0;
        if (metrica === 'venta') valor = r.venta;
        else if (metrica === 'sin-impuestos') valor = r.venta - r.impuesto;
        else if (metrica === 'ordenes') valor = r.ordenes;
        else if (metrica === 'ticket-promedio') valor = r.ordenes ? r.venta / r.ordenes : 0;
        return { localNombre: r.localNombre, periodo: r.periodo, sortKey: r.sortKey, valor };
    });
}

function renderizarTablaMatriz(data, metrica) {
    const thead = document.getElementById('tableHeaders'), tbody = document.getElementById('tableBody');
    if (!data || !data.length) {
        ultimaMatriz = null;
        thead.innerHTML = '<th>Local</th>';
        tbody.innerHTML = '<tr><td class="empty">No hay registros para este rango de fechas y locales seleccionados.</td></tr>';
        return;
    }

    const esDinero = metrica !== 'ordenes', dec = esDinero ? 2 : 0, pref = esDinero ? '$ ' : '';
    const sumable = metrica !== 'ticket-promedio';

    data.sort((a, b) => a.sortKey - b.sortKey);
    const periodos = [...new Set(data.map(i => i.periodo))];
    const mapaValores = new Map(data.map(i => [i.localNombre + '|' + i.periodo, Number(i.valor || 0)]));
    const valor = (l, p) => mapaValores.get(l + '|' + p) || 0;
    const max = Math.max(...data.map(i => Number(i.valor || 0)), 1);

    // Total por local (para ticket promedio es el promedio de los períodos con datos)
    const totalLocal = l => {
        const vs = periodos.map(p => valor(l, p));
        const s = vs.reduce((a, b) => a + b, 0);
        return sumable ? s : s / (vs.filter(v => v > 0).length || 1);
    };
    // Valor por el que se ordena cada local según la columna elegida (null = por nombre)
    const clave = l => ordenColumna === 'TOTAL' ? totalLocal(l)
        : periodos.includes(ordenColumna) ? valor(l, ordenColumna) : null;

    // si la columna elegida ya no existe (por ejemplo al pasar de semanal a diario), se ordena por Total con la misma dirección
    if (ordenColumna !== 'LOCAL' && ordenColumna !== 'TOTAL' && !periodos.includes(ordenColumna)) ordenColumna = 'TOTAL';

    let locales = [...new Set(data.map(i => i.localNombre))];
    locales.sort((a, b) => {
        const ka = clave(a), kb = clave(b);
        if (ka === null) return ordenDir === 'asc' ? a.localeCompare(b) : b.localeCompare(a);
        return (ordenDir === 'asc' ? ka - kb : kb - ka) || a.localeCompare(b);
    });

    ultimaMatriz = { locales, periodos, valor, sumable, esDinero, metrica };

    const celda = v => {
        const alfa = v > 0 ? (0.08 + 0.55 * v / max).toFixed(2) : '0';
        const fondo = 'rgba(246, 195, 67, ' + alfa + ')';
        return `<td style="background:${fondo}">${v ? pref + fmt(v, dec) : '–'}</td>`;
    };

    const cls = c => 'th-orden' + (ordenColumna === c ? (ordenDir === 'asc' ? ' orden-asc' : ' orden-desc') : '');
    thead.innerHTML = `<th class="${cls('LOCAL')}" onclick="ordenarPorColumna('LOCAL')">Local</th>` +
        periodos.map(p => `<th class="${cls(p)}" onclick="ordenarPorColumna('${p}')">${p}</th>`).join('') +
        (sumable ? `<th class="${cls('TOTAL')}" onclick="ordenarPorColumna('TOTAL')">Total</th>` : '');

    let html = locales.map(l => {
        const vs = periodos.map(p => valor(l, p));
        const sumaFila = vs.reduce((a, b) => a + b, 0);
        return `<tr><td><b>${esc(l)}</b></td>${vs.map(celda).join('')}` +
            (sumable ? `<td><b>${pref}${fmt(sumaFila, dec)}</b></td>` : '') + '</tr>';
    }).join('');

    if (sumable && locales.length > 1) {
        const tot = periodos.map(p => locales.reduce((a, l) => a + valor(l, p), 0));
        const sumaTotalGral = tot.reduce((a, b) => a + b, 0);
        html += `<tr class="total"><td>Total General</td>${tot.map(v => `<td>${pref}${fmt(v, dec)}</td>`).join('')}<td>${pref}${fmt(sumaTotalGral, dec)}</td></tr>`;
    }
    tbody.innerHTML = html;
    sincronizarSelectOrden();
}

// Deja el desplegable "Ordenar por" mostrando lo que realmente está aplicado
function sincronizarSelectOrden() {
    const sel = document.getElementById('ordenSelect');
    if (!sel) return;
    let v = 'personalizado';
    if (ordenColumna === 'LOCAL' && ordenDir === 'asc') v = 'alfabetico';
    else if (ordenColumna === 'TOTAL') v = ordenDir === 'desc' ? 'mayor-menor' : 'menor-mayor';

    let opt = sel.querySelector('option[value="personalizado"]');
    if (v === 'personalizado') {
        if (!opt) {
            opt = document.createElement('option');
            opt.value = 'personalizado';
            sel.appendChild(opt);
        }
        const dir = ordenDir === 'desc' ? 'mayor a menor' : 'menor a mayor';
        opt.textContent = ordenColumna === 'LOCAL' ? 'Local (Z-A)' : `Columna ${ordenColumna} (${dir})`;
    } else if (opt) {
        opt.remove();
    }
    sel.value = v;
}

// Barra de desplazamiento horizontal también arriba de las tablas anchas
function iniciarScrollSuperior(wrap) {
    if (!wrap || wrap.dataset.scrollSup) return;
    wrap.dataset.scrollSup = '1';
    const sup = document.createElement('div');
    sup.className = 'scroll-sup d-none';
    const inner = document.createElement('div');
    sup.appendChild(inner);
    wrap.parentNode.insertBefore(sup, wrap);

    sup.addEventListener('scroll', () => { if (wrap.scrollLeft !== sup.scrollLeft) wrap.scrollLeft = sup.scrollLeft; });
    wrap.addEventListener('scroll', () => { if (sup.scrollLeft !== wrap.scrollLeft) sup.scrollLeft = wrap.scrollLeft; });

    const actualizar = () => {
        inner.style.width = wrap.scrollWidth + 'px';
        sup.classList.toggle('d-none', wrap.scrollWidth <= wrap.clientWidth + 1);
    };
    if (window.ResizeObserver) {
        const ro = new ResizeObserver(actualizar);
        ro.observe(wrap);
        const tabla = wrap.querySelector('table');
        if (tabla) ro.observe(tabla);
    }
    actualizar();
}

function exportarExcel() {
    const tabla = document.getElementById('matrizTable');
    if (!tabla || tabla.rows.length <= 1) {
        mostrarModalSao('No hay datos en la matriz para exportar.');
        return;
    }
    const fechaActual = new Date().toISOString().slice(0, 10);
    const nombreArchivo = `Reporte_SAO_Toteat_${modoActual.toUpperCase()}_${fechaActual}.xlsx`;

    const wb = XLSX.utils.table_to_book(tabla, { sheet: "Matriz Analitica" });
    XLSX.writeFile(wb, nombreArchivo);
}

// ---------- CHAT IA ----------
function interpretarRespuestaIA(textoCrudo) {
    if (!textoCrudo) return { quien: 'bot', texto: 'La IA no devolvió ninguna respuesta.', tabla: null };

    let limpio = textoCrudo.trim();
    limpio = limpio.replace(/^```json\s*/i, '').replace(/^```\s*/, '').replace(/```\s*$/, '').trim();

    let parsed;
    try {
        parsed = JSON.parse(limpio);
    } catch (e) {
        return { quien: 'bot', texto: textoCrudo, tabla: null };
    }

    if (!parsed || typeof parsed !== 'object') {
        return { quien: 'bot', texto: textoCrudo, tabla: null };
    }

    const esTablaValida = obj => obj && Array.isArray(obj.columnas) && Array.isArray(obj.filas);

    if (typeof parsed.respuesta === 'string') {
        return { quien: 'bot', texto: parsed.respuesta, tabla: esTablaValida(parsed.tabla) ? parsed.tabla : null };
    }

    if (esTablaValida(parsed)) {
        return { quien: 'bot', texto: 'Aquí tenés los datos que pediste:', tabla: parsed };
    }

    if (esTablaValida(parsed.tabla)) {
        return { quien: 'bot', texto: 'Aquí tenés los datos que pediste:', tabla: parsed.tabla };
    }

    return { quien: 'bot', texto: textoCrudo, tabla: null };
}

function renderMensajeChat(m, indice) {
    const claseQuien = m.quien === 'user' ? 'user' : 'bot';
    let html = `<div class="msg ${claseQuien}">`;
    html += `<div>${esc(m.texto || '').replace(/\n/g, '<br>')}</div>`;

    if (m.tabla && m.tabla.columnas && m.tabla.columnas.length) {
        html += `<div class="chat-tabla-wrap">`;
        html += `<table class="chat-tabla"><thead><tr>` +
            m.tabla.columnas.map(c => `<th>${esc(String(c))}</th>`).join('') +
            `</tr></thead><tbody>` +
            m.tabla.filas.map(fila =>
                `<tr>${fila.map(v => `<td>${esc(String(v ?? ''))}</td>`).join('')}</tr>`
            ).join('') +
            `</tbody></table>`;
        html += `<button class="btn-tabla-excel" onclick="exportarTablaChat(${indice})">` +
            `<i class="bi bi-file-earmark-excel-fill"></i> Descargar Excel</button>`;
        html += `</div>`;
    }

    html += `</div>`;
    return html;
}

function exportarTablaChat(indice) {
    const m = historialChatGlobal[indice];
    if (!m || !m.tabla) return;

    const datos = [m.tabla.columnas, ...m.tabla.filas];
    const ws = XLSX.utils.aoa_to_sheet(datos);
    const wb = XLSX.utils.book_new();
    XLSX.utils.book_append_sheet(wb, ws, 'Datos SAO');

    const fechaActual = new Date().toISOString().slice(0, 10);
    XLSX.writeFile(wb, `Consulta_IA_SAO_${fechaActual}.xlsx`);
}

function sincronizarHistorialChats() {
    const chatContainer = document.getElementById('chatContainer');
    const popupChatMsgs = document.getElementById('popupChatMsgs');

    const htmlMensajes = historialChatGlobal.map((m, i) => renderMensajeChat(m, i)).join('');

    if (chatContainer) {
        chatContainer.innerHTML = htmlMensajes;
        chatContainer.scrollTop = chatContainer.scrollHeight;
    }
    if (popupChatMsgs) {
        popupChatMsgs.innerHTML = htmlMensajes;
        popupChatMsgs.scrollTop = popupChatMsgs.scrollHeight;
    }
}

async function enviarMensajeIA(inputId) {
    const input = document.getElementById(inputId);
    if (!input) return;

    const texto = input.value.trim();
    if (!texto) return;

    historialChatGlobal.push({ quien: 'user', texto: texto, tabla: null });
    input.value = '';
    sincronizarHistorialChats();

    historialChatGlobal.push({ quien: 'bot', texto: 'Analizando los datos de SÃO…', tabla: null });
    sincronizarHistorialChats();

    const indiceCarga = historialChatGlobal.length - 1;

    try {
        const response = await api('/api/ia/preguntar', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ pregunta: texto })
        });

        const data = await response.json().catch(() => ({}));

        historialChatGlobal[indiceCarga] = response.ok
            ? interpretarRespuestaIA(data.respuesta)
            : { quien: 'bot', texto: data.respuesta || 'El servidor de IA devolvió un error.', tabla: null };

    } catch (error) {
        console.error(error);
        if (historialChatGlobal[indiceCarga]) {
            historialChatGlobal[indiceCarga] = { quien: 'bot', texto: 'No se pudo establecer comunicación con el servidor analítico de SÃO.', tabla: null };
        }
    }

    sincronizarHistorialChats();
}

const enviarChatSeccion = () => enviarMensajeIA('chatInput');
const enviarPopupIA = () => enviarMensajeIA('popupInput');

const toggleChatFlotante = () => {
    const popup = document.getElementById('chatPopupCard');
    if (popup) {
        popup.classList.toggle('d-none');
        if (!popup.classList.contains('d-none')) {
            sincronizarHistorialChats();
        }
    }
};

// ---------- PERSONAL ----------
async function cargarTablaPersonal() {
    const tbody = document.getElementById('tablaPersonalBody');
    if (!tbody) return;

    try {
        const res = await api('/api/usuarios');
        if (!res.ok) throw new Error();
        const usuarios = await res.json();

        tbody.innerHTML = usuarios.map(u => `
            <tr>
                <td>
                    <button class="btn btn-sm btn-outline-danger" onclick="eliminarUsuario(${u.id})"><i class="bi bi-trash"></i></button>
                </td>
                <td class="fw-bold">${esc(u.username)}</td>
                <td>${esc(u.email || 'No registrado')}</td>
                <td>
                    <span class="badge ${u.esAdmin ? 'bg-warning text-dark' : 'bg-secondary'}">${u.esAdmin ? 'Dueño / Administrador' : 'Gerente / Restringido'}</span>
                    ${u.activo ? '' : '<span class="badge bg-light text-dark border ms-1">Invitación pendiente</span>'}
                </td>
                <td class="small text-muted">${u.esAdmin ? `Todos los locales (${TODOS_LOS_LOCALES.length})` : (u.localesPermitidos && u.localesPermitidos.length ? esc(u.localesPermitidos.join(', ')) : 'Ninguno')}</td>
            </tr>
        `).join('');
    } catch (e) {
        console.error(e);
        tbody.innerHTML = '<tr><td colspan="5" class="text-danger text-center">Error al cargar el personal.</td></tr>';
    }
}

function abrirModalUsuario() {
    const inputUsername = document.getElementById('formUsername');
    const inputEmail = document.getElementById('formEmail');
    const inputBuscador = document.getElementById('buscadorLocalesModal');

    if (inputUsername) inputUsername.value = '';
    if (inputEmail) inputEmail.value = '';
    if (inputBuscador) inputBuscador.value = '';

    const checkAdmin = document.getElementById('formEsAdmin');
    if (checkAdmin) checkAdmin.checked = false;

    toggleAdminLocales(false);
    renderizarChecklistModalForm([]);
    new bootstrap.Modal(document.getElementById('modalUsuario')).show();
}

function toggleAdminLocales(esAdmin) {
    const contenedor = document.getElementById('contenedorLocalesAsignables');
    if (contenedor) {
        contenedor.style.display = esAdmin ? 'none' : 'block';
    }
}

function renderizarChecklistModalForm(seleccionados = []) {
    const contenedor = document.getElementById('checklistFormLocales');
    if (!contenedor) return;

    contenedor.innerHTML = TODOS_LOS_LOCALES.map((local, idx) => {
        const checked = seleccionados.includes(local) ? 'checked' : '';
        return `
            <div class="col-md-6">
                <div class="form-check">
                    <input class="form-check-input modal-local-cb" type="checkbox" value="${esc(local)}" id="m_loc_${idx}" ${checked}>
                    <label class="form-check-label small" for="m_loc_${idx}">${esc(local)}</label>
                </div>
            </div>
        `;
    }).join('');
}

function filtrarLocalesModal(filtro) {
    const textoFiltro = filtro.toLowerCase().trim();
    document.querySelectorAll('#checklistFormLocales > div').forEach(item => {
        const label = item.querySelector('label');
        if (label) {
            item.style.display = label.textContent.toLowerCase().includes(textoFiltro) ? '' : 'none';
        }
    });
}

async function guardarUsuario() {
    const username = document.getElementById('formUsername').value.trim();
    const email = document.getElementById('formEmail').value.trim();
    const esAdmin = document.getElementById('formEsAdmin').checked;

    let localesPermitidos = [];
    if (!esAdmin) {
        localesPermitidos = Array.from(document.querySelectorAll('.modal-local-cb:checked'))
            .map(cb => cb.value);
    }

    if (!username || !email) {
        mostrarModalSao('El nombre de usuario y el correo electrónico son obligatorios.');
        return;
    }

    try {
        const res = await api('/api/usuarios', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ username, email, esAdmin, localesPermitidos })
        });

        if (!res.ok) {
            const err = await res.json().catch(() => ({}));
            throw new Error(err.error || 'Error al invitar usuario');
        }

        bootstrap.Modal.getInstance(document.getElementById('modalUsuario')).hide();
        mostrarModalSao('¡Invitación de usuario enviada con éxito!');
        cargarTablaPersonal();
    } catch (e) {
        mostrarModalSao(e.message);
    }
}

let usuarioAEliminarId = null;

function eliminarUsuario(id) {
    usuarioAEliminarId = id;
    const modalEl = document.getElementById('modalConfirmarEliminar');
    if (modalEl && window.bootstrap) {
        new bootstrap.Modal(modalEl).show();
    } else {
        if (confirm('¿Estás seguro de que deseas eliminar este usuario?')) {
            usuarioAEliminarId = id;
            confirmarEliminacionUsuario();
        }
    }
}

async function confirmarEliminacionUsuario() {
    if (!usuarioAEliminarId) return;
    const id = usuarioAEliminarId;

    const modalEl = document.getElementById('modalConfirmarEliminar');
    if (modalEl && window.bootstrap) {
        bootstrap.Modal.getInstance(modalEl)?.hide();
    }

    try {
        const res = await api(`/api/usuarios/${id}`, { method: 'DELETE' });
        if (!res.ok) {
            const err = await res.json().catch(() => ({}));
            throw new Error(err.error || 'No se pudo eliminar el usuario');
        }

        mostrarModalSao('Usuario eliminado correctamente.');
        cargarTablaPersonal();
    } catch (e) {
        mostrarModalSao(e.message);
    } finally {
        usuarioAEliminarId = null;
    }
}

function abrirModalCambiarPassword() {
    document.getElementById('passActual').value = '';
    document.getElementById('passNueva').value = '';
    new bootstrap.Modal(document.getElementById('modalCambiarPassword')).show();
}

async function enviarCambioPassword() {
    const passwordActual = document.getElementById('passActual').value.trim();
    const nuevaPassword = document.getElementById('passNueva').value.trim();

    if (!nuevaPassword) {
        mostrarModalSao('Por favor ingresa la nueva contraseña.');
        return;
    }
    if (nuevaPassword.length < 8) {
        mostrarModalSao('La nueva contraseña debe tener al menos 8 caracteres.');
        return;
    }

    try {
        const res = await api('/api/usuarios/cambiar-password', {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ passwordActual, nuevaPassword })
        });

        const data = await res.json();
        if (!res.ok) {
            mostrarModalSao(data.error || 'No se pudo actualizar la contraseña.');
            return;
        }

        bootstrap.Modal.getInstance(document.getElementById('modalCambiarPassword')).hide();
        mostrarModalSao('¡Contraseña actualizada con éxito!');
    } catch (e) {
        console.error(e);
        mostrarModalSao(e.message || 'Error de conexión con el servidor.');
    }
}

// ---------- SELECTOR DE LOCALES (compartido por Reporte IVA, Resumen y Análisis) ----------
const localesDesmarcados = { iva: new Set(), res: new Set(), ana: new Set() };
let ivaDatosCache = null;
let resDatosCache = null;
let resumenActual = null;

function selectorLocalesRender(pref, locales) {
    if (!localesDesmarcados[pref]) {
        localesDesmarcados[pref] = new Set();
    }
    const cont = document.getElementById(pref + 'LocalesChecklist');
    if (!cont) return;
    cont.innerHTML = locales.map((l, i) => `
        <div class="col-6 col-md-4 col-lg-3">
            <div class="form-check">
                <input class="form-check-input ${pref}-local-cb" type="checkbox" value="${esc(l)}" id="${pref}_loc_${i}"
                       ${localesDesmarcados[pref].has(l) ? '' : 'checked'} onchange="selectorLocalesCambio('${pref}')">
                <label class="form-check-label small" for="${pref}_loc_${i}">${esc(l)}</label>
            </div>
        </div>`).join('');
}

function selectorLocalesCambio(pref) {
    if (!localesDesmarcados[pref]) {
        localesDesmarcados[pref] = new Set();
    }
    document.querySelectorAll('.' + pref + '-local-cb').forEach(cb => {
        if (cb.checked) localesDesmarcados[pref].delete(cb.value);
        else localesDesmarcados[pref].add(cb.value);
    });
    if (pref === 'iva' && ivaDatosCache) mostrarReporteIvaFiltrado();
    if (pref === 'res' && resDatosCache) mostrarResumenFiltrado();
    if (pref === 'ana' && typeof mostrarAnalisisFiltrado === 'function') mostrarAnalisisFiltrado();
}

function selectorLocalesTodos(pref, estado) {
    if (!localesDesmarcados[pref]) {
        localesDesmarcados[pref] = new Set();
    }
    document.querySelectorAll('.' + pref + '-local-cb').forEach(cb => { cb.checked = estado; });
    selectorLocalesCambio(pref);
}

function selectorLocalesContador(pref) {
    const total = document.querySelectorAll('.' + pref + '-local-cb').length;
    const marcados = document.querySelectorAll('.' + pref + '-local-cb:checked').length;
    const el = document.getElementById(pref + 'LocalesContador');
    if (el) el.textContent = total ? `(${marcados}/${total})` : '';
}

function localesDisponibles(deLosDatos) {
    const base = usuarioActual.esAdmin ? TODOS_LOS_LOCALES : (usuarioActual.localesPermitidos || []);
    return [...new Set([...base, ...deLosDatos])].sort();
}

function rangoDeFechas(pref) {
    const desdeEl = document.getElementById(pref + 'Desde');
    const hastaEl = document.getElementById(pref + 'Hasta');
    if (!desdeEl.value) desdeEl.value = configAjustes.fechaInicio;
    if (!hastaEl.value) hastaEl.value = configAjustes.fechaFin;
    if (desdeEl.value > hastaEl.value) {
        mostrarModalSao('La fecha de inicio no puede ser posterior a la fecha final.');
        return null;
    }
    return { desde: desdeEl.value, hasta: hastaEl.value };
}

// ---------- REPORTE DE IVA ----------
async function cargarReporteIva() {
    if (!usuarioActual) return;
    const rango = rangoDeFechas('iva');
    if (!rango) return;

    document.getElementById('ivaTableBody').innerHTML = '<tr><td colspan="11" class="empty">Calculando…</td></tr>';
    try {
        const res = await api(`/api/reportes/iva?desde=${rango.desde}&hasta=${rango.hasta}`);
        if (!res.ok) throw new Error('Error al calcular el reporte de IVA');
        ivaDatosCache = await res.json();
        selectorLocalesRender('iva', localesDisponibles(ivaDatosCache.locales.map(f => f.local)));
        mostrarReporteIvaFiltrado();
    } catch (e) {
        console.error(e);
        document.getElementById('ivaTableBody').innerHTML =
            '<tr><td colspan="11" class="empty">No pudimos calcular el reporte de IVA.</td></tr>';
    }
}

function mostrarReporteIvaFiltrado() {
    const filas = ivaDatosCache.locales.filter(f => !localesDesmarcados.iva.has(f.local));
    selectorLocalesContador('iva');
    renderizarReporteIva(filas, ivaDatosCache.avisos || []);
}

function renderizarReporteIva(filas, avisos) {
    const money = v => '$ ' + fmt(v, 2);
    const suma = k => filas.reduce((a, f) => a + Number(f[k] || 0), 0);

    const aviso = document.getElementById('ivaAviso');
    if (avisos.length) {
        aviso.innerHTML = '<i class="bi bi-exclamation-triangle-fill"></i> ' + avisos.map(esc).join(' ');
        aviso.classList.remove('d-none');
    } else {
        aviso.classList.add('d-none');
    }

    const iva105 = suma('iva105'), iva21 = suma('iva21');
    const ivaTotal = suma('ivaTotal'), ivaNoFiscal = suma('ivaNoFiscal');
    const ventaTotal = suma('bruto105') + suma('bruto21') + suma('brutoSinIva') + suma('brutoOtras');

    document.getElementById('kpiIva105').textContent = money(iva105);
    document.getElementById('kpiVenta105').textContent = 'Vendido con IVA: ' + money(suma('bruto105'));
    document.getElementById('kpiIva21').textContent = money(iva21);
    document.getElementById('kpiVenta21').textContent = 'Vendido con IVA: ' + money(suma('bruto21'));
    document.getElementById('kpiIvaTotal').textContent = money(ivaTotal);
    document.getElementById('kpiVentaNeta').textContent = 'Venta neta (sin IVA): ' + money(ventaTotal - ivaTotal);
    document.getElementById('kpiIvaFiscal').textContent = money(ivaTotal - ivaNoFiscal);
    document.getElementById('kpiIvaFiscalNota').textContent =
        ivaNoFiscal ? `Excluye ${money(ivaNoFiscal)} de IVA cobrado en medios no fiscalizados` : 'No hay ventas en medios no fiscalizados';

    const tbody = document.getElementById('ivaTableBody');
    const barras = document.getElementById('ivaBarras');
    if (!filas.length) {
        tbody.innerHTML = '<tr><td colspan="11" class="empty">No hay ventas para este rango y estos locales.</td></tr>';
        barras.innerHTML = '';
        return;
    }

    const celdas = f => [f.bruto105, f.neto105, f.iva105, f.bruto21, f.neto21, f.iva21, f.brutoSinIva,
        f.ivaTotal, f.ivaNoFiscal, Number(f.ivaTotal) - Number(f.ivaNoFiscal)]
        .map(v => `<td>${Number(v) ? money(v) : '–'}</td>`).join('');

    let html = filas.map(f => `<tr><td><b>${esc(f.local)}</b></td>${celdas(f)}</tr>`).join('');
    if (filas.length > 1) {
        const tot = ['bruto105', 'neto105', 'iva105', 'bruto21', 'neto21', 'iva21', 'brutoSinIva', 'ivaTotal', 'ivaNoFiscal']
            .map(k => `<td>${money(suma(k))}</td>`).join('') + `<td>${money(ivaTotal - ivaNoFiscal)}</td>`;
        html += `<tr class="total"><td>Total General</td>${tot}</tr>`;
    }
    tbody.innerHTML = html;

    barras.innerHTML = filas.map(f => {
        const b105 = Number(f.bruto105), b21 = Number(f.bruto21), tot = b105 + b21;
        const p105 = tot ? (b105 / tot * 100) : 0, p21 = tot ? 100 - p105 : 0;
        return `
            <div class="iva-fila">
                <div class="iva-local">${esc(f.local)}</div>
                <div class="iva-bar">
                    <div class="b105" style="width:${p105.toFixed(1)}%" title="10,5%: ${money(b105)}"></div>
                    <div class="b21" style="width:${p21.toFixed(1)}%" title="21%: ${money(b21)}"></div>
                </div>
                <div class="iva-pct">${fmt(p105, 1)}% / ${fmt(p21, 1)}%</div>
            </div>`;
    }).join('');
}

function exportarExcelIva() {
    const tabla = document.getElementById('ivaTable');
    if (!tabla || tabla.rows.length <= 1 || tabla.querySelector('td.empty')) {
        mostrarModalSao('No hay datos del reporte de IVA para exportar.');
        return;
    }
    const wb = XLSX.utils.table_to_book(tabla, { sheet: 'IVA por alicuota' });
    XLSX.writeFile(wb, `Reporte_IVA_SAO_${new Date().toISOString().slice(0, 10)}.xlsx`);
}

// ---------- RESUMEN DE VENTAS ----------
async function cargarResumenVentas() {
    if (!usuarioActual) return;
    const rango = rangoDeFechas('res');
    if (!rango) return;

    document.getElementById('resumenMediosBody').innerHTML = '<tr><td colspan="5" class="empty">Calculando…</td></tr>';
    try {
        const res = await api(`/api/reportes/resumen?desde=${rango.desde}&hasta=${rango.hasta}`);
        if (!res.ok) throw new Error('Error al calcular el resumen de ventas');
        resDatosCache = await res.json();
        selectorLocalesRender('res', localesDisponibles(resDatosCache.locales.map(f => f.local)));
        mostrarResumenFiltrado();
    } catch (e) {
        console.error(e);
        document.getElementById('resumenMediosBody').innerHTML =
            '<tr><td colspan="5" class="empty">No pudimos calcular el resumen de ventas.</td></tr>';
    }
}

function mostrarResumenFiltrado() {
    const visible = f => !localesDesmarcados.res.has(f.local);
    selectorLocalesContador('res');
    renderizarResumen(resDatosCache.locales.filter(visible), resDatosCache.medios.filter(visible));
}

function renderizarResumen(locales, medios) {
    const money = v => '$ ' + fmt(v, 2);
    const suma = k => locales.reduce((a, f) => a + Number(f[k] || 0), 0);

    const conDesc = suma('ventaConDescuentos'), desc = suma('descuentos'), imp = suma('impuestos');
    const prop = suma('propinas'), personas = suma('personas'), ordenes = suma('ordenes');
    const noFiscal = suma('ventaNoFiscal'), impNoFiscal = suma('impuestosNoFiscal');
    const fiscal = conDesc - noFiscal, impFiscal = imp - impNoFiscal;

    const fila = (titulo, valor, fuerte, sub) =>
        `<div class="res-fila${fuerte ? ' res-fuerte' : ''}"><span>${titulo}</span><span>${valor}${sub ? `<em class="res-sub">${sub}</em>` : ''}</span></div>`;

    const izquierda = [
        ['Total venta bruta', money(conDesc + desc)],
        ['Total descuentos', money(-desc)],
        ['Total venta bruta con descuentos', money(conDesc), true],
        ['Impuestos', money(imp)],
        ['Venta neta', money(conDesc - imp), true],
        ['Número de personas', fmt(personas, 0), false, personas ? money(conDesc / personas) + '/pax' : ''],
        ['Número de órdenes', fmt(ordenes, 0)],
        ['Total propinas', money(prop)]
    ];
    const derecha = [
        ['Venta total cobrada', money(conDesc)],
        ['(−) Cobrada en medios no fiscalizados', money(noFiscal), false, conDesc ? fmt(noFiscal / conDesc * 100, 1) + '%' : ''],
        ['Venta fiscalizada', money(fiscal), true],
        ['Impuestos según Toteat', money(imp)],
        ['(−) Impuestos de medios no fiscalizados', money(impNoFiscal)],
        ['Impuestos fiscalizados', money(impFiscal), true],
        ['Venta neta fiscalizada', money(fiscal - impFiscal), true]
    ];
    document.getElementById('resumenListaToteat').innerHTML = izquierda.map(a => fila(...a)).join('');
    document.getElementById('resumenListaFiscal').innerHTML = derecha.map(a => fila(...a)).join('');

    const porMedio = new Map();
    medios.forEach(m => {
        const x = porMedio.get(m.medio) || { medio: m.medio, fiscalizado: m.fiscalizado, monto: 0, trans: 0 };
        x.monto += Number(m.monto);
        x.trans += Number(m.transacciones);
        porMedio.set(m.medio, x);
    });
    const lista = [...porMedio.values()].sort((a, b) => b.monto - a.monto);
    const totalMedios = lista.reduce((a, x) => a + x.monto, 0);
    const totalTrans = lista.reduce((a, x) => a + x.trans, 0);

    const tbody = document.getElementById('resumenMediosBody');
    if (!lista.length) {
        tbody.innerHTML = '<tr><td colspan="5" class="empty">No hay ventas para este rango y estos locales.</td></tr>';
    } else {
        // "Fiscalizado" ya no se edita: se define en la configuración (toteat.medios-no-fiscales)
        tbody.innerHTML = lista.map(x =>
                `<tr><td><b>${esc(x.medio)}</b></td><td style="text-align:center">${x.fiscalizado ? 'Sí' : 'No'}</td>` +
                `<td>${money(x.monto)}</td><td>${totalMedios ? fmt(x.monto / totalMedios * 100, 1) : '0,0'}%</td><td>${fmt(x.trans, 0)}</td></tr>`
            ).join('') +
            `<tr class="total"><td>TOTAL</td><td></td><td>${money(totalMedios)}</td><td>100%</td><td>${fmt(totalTrans, 0)}</td></tr>`;
    }

    resumenActual = { izquierda, derecha, lista };
}

function exportarExcelResumen() {
    if (!resumenActual) {
        mostrarModalSao('No hay datos del resumen para exportar.');
        return;
    }
    const txt = a => [a[0], a[1] + (a[3] ? ' (' + a[3] + ')' : '')];
    const datos = [
        ['Resumen de ventas', ''], ...resumenActual.izquierda.map(txt), ['', ''],
        ['Solo ventas fiscalizadas', ''], ...resumenActual.derecha.map(txt), ['', ''],
        ['Forma de pago', 'Fiscalizado', 'Cobrado', 'Transacciones'],
        ...resumenActual.lista.map(x => [x.medio, x.fiscalizado ? 'Sí' : 'No', x.monto, x.trans])
    ];
    const wb = XLSX.utils.book_new();
    XLSX.utils.book_append_sheet(wb, XLSX.utils.aoa_to_sheet(datos), 'Resumen de ventas');
    XLSX.writeFile(wb, `Resumen_Ventas_SAO_${new Date().toISOString().slice(0, 10)}.xlsx`);
}

// Actualización automática silenciosa en el cliente cada 5 minutos (300000 ms)
setInterval(async () => {
    if (!usuarioActual) return;
    try {
        cacheOrdenes = null;
        await cargarKpis();
        const matrizVisible = document.getElementById('contenedorMatriz') &&
            !document.getElementById('contenedorMatriz').classList.contains('d-none');
        if (matrizVisible) {
            await cargarReporteMatriz();
        }
        console.log('🔄 Datos de Toteat actualizados en segundo plano.');
    } catch (e) {
        console.error('Error en la actualización automática de datos:', e);
    }
}, 300000);

// ---------- SINCRONIZAR CON TOTEAT (solo administradores) ----------
async function sincronizarAhora() {
    const btn = document.getElementById('btnSync');
    const original = btn.innerHTML;
    btn.disabled = true;
    btn.innerHTML = '<span class="spinner-border spinner-border-sm"></span> Sincronizando…';
    try {
        const res = await api('/api/sync/ahora', { method: 'POST' });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) { mostrarModalSao(data.mensaje || 'No se pudo iniciar.'); return; }

        for (let i = 0; i < 100; i++) {            // máx. ~5 minutos esperando
            await new Promise(r => setTimeout(r, 3000));
            const est = await (await api('/api/sync/estado')).json();
            if (!est.enCurso) break;
        }
        await refrescarPantalla();
    } catch (e) {
        console.error(e);
    } finally {
        btn.disabled = false;
        btn.innerHTML = original;
    }
}