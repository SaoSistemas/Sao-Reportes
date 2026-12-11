let anaDatos = null;
let anaVista = null;
const anaCharts = {};
const COLORES_TORTA = ['#44a8af', '#e36a18', '#e8a817', '#2c7a80', '#f2a56b', '#8fd0d4', '#b9a89a'];
const anaMoney = v => '$ ' + fmt(v, 2);
const ANA_TABLAS = ['anaDescBody', 'anaCatBody', 'anaTopBody', 'anaCanalesBody', 'anaNcBody', 'anaCpBody'];

async function cargarAnalisis() {
    if (!usuarioActual) return;

    const inputDesde = document.getElementById('anaDesde');
    const inputHasta = document.getElementById('anaHasta');
    if (inputDesde && !inputDesde.value) inputDesde.value = configAjustes.fechaInicio;
    if (inputHasta && !inputHasta.value) inputHasta.value = configAjustes.fechaFin;

    const rango = rangoDeFechas('ana');
    if (!rango) return;

    const q = `?desde=${rango.desde}&hasta=${rango.hasta}`;
    ANA_TABLAS.forEach(id => {
        const el = document.getElementById(id);
        if (el) el.innerHTML = '<tr><td colspan="5" class="empty">Calculando…</td></tr>';
    });

    try {
        const [descuentos, categorias, horas, topProductos, canales, notasCredito, consumoPersonal] = await Promise.all(
            ['descuentos', 'categorias', 'horas', 'top-productos', 'canales', 'notas-credito', 'consumo-personal'].map(async p => {
                const r = await api(`/api/reportes/${p}${q}`);
                if (!r.ok) throw new Error('Error en ' + p);
                return r.json();
            }));

        anaDatos = { descuentos, categorias, horas, topProductos, canales, notasCredito, consumoPersonal };
        const locales = [...new Set([...descuentos, ...categorias, ...horas].map(f => f.local || f[0]))];
        selectorLocalesRender('ana', localesDisponibles(locales));
        mostrarAnalisisFiltrado();
    } catch (e) {
        console.error(e);
        ANA_TABLAS.forEach(id => {
            const el = document.getElementById(id);
            if (el) el.innerHTML = '<tr><td colspan="5" class="empty">No pudimos calcular el análisis.</td></tr>';
        });
    }
}

function mostrarAnalisisFiltrado() {
    const visible = f => !localesDesmarcados.ana.has(f.local || f[0]);
    selectorLocalesContador('ana');
    anaVista = {};

    if (anaDatos.descuentos) renderDescuentos(anaDatos.descuentos.filter(visible));
    if (anaDatos.categorias) renderCategorias(anaDatos.categorias.filter(visible));
    if (anaDatos.horas) renderHoras(anaDatos.horas.filter(visible));
    if (anaDatos.topProductos) renderTopProductos(anaDatos.topProductos.filter(visible));
    if (anaDatos.canales) renderCanales(anaDatos.canales.filter(visible));
    if (anaDatos.notasCredito) renderNotasCredito(anaDatos.notasCredito.filter(visible));
    if (anaDatos.consumoPersonal) renderConsumoPersonal(anaDatos.consumoPersonal.filter(visible));
}

function dibujarTorta(id, items, esDinero) {
    const canvas = document.getElementById(id);
    if (!canvas) return;
    anaCharts[id]?.destroy();
    anaCharts[id] = null;
    const positivos = items.filter(x => x.valor > 0).sort((a, b) => b.valor - a.valor);
    if (!positivos.length) return;

    const datos = positivos.slice(0, 6);
    const resto = positivos.slice(6).reduce((a, x) => a + x.valor, 0);
    if (resto > 0) datos.push({ nombre: 'Otros', valor: resto });

    anaCharts[id] = new Chart(canvas, {
        type: 'doughnut',
        data: {
            labels: datos.map(x => x.nombre),
            datasets: [{ data: datos.map(x => x.valor), backgroundColor: COLORES_TORTA, borderWidth: 2 }]
        },
        options: {
            maintainAspectRatio: false,
            plugins: {
                legend: { position: 'right', labels: { boxWidth: 12, font: { size: 12 } } },
                tooltip: {
                    callbacks: {
                        label: c => {
                            const total = c.dataset.data.reduce((a, b) => a + b, 0);
                            return `${c.label}: ${esDinero ? '$ ' : ''}${fmt(c.parsed, esDinero ? 2 : 0)} (${fmt(c.parsed / total * 100, 1)}%)`;
                        }
                    }
                }
            }
        }
    });
}

let anaDescExpandido = false;
const MAX_MOTIVOS = 10;
const normMotivo = t => String(t).toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/\s+/g, ' ').trim();

function renderDescuentos(filas) {
    // Motivos agrupados sin distinguir mayúsculas ni tildes; el consumo personal va aparte en una sola línea
    const agg = new Map();
    let personalMonto = 0, personalCant = 0;
    filas.forEach(f => {
        if (f.consumoPersonal) {
            personalMonto += Number(f.monto);
            personalCant += Number(f.cantidad);
            return;
        }
        const k = normMotivo(f.motivo);
        const x = agg.get(k) || { motivo: f.motivo, cantidad: 0, monto: 0 };
        x.cantidad += Number(f.cantidad);
        x.monto += Number(f.monto);
        agg.set(k, x);
    });
    const comercial = [...agg.values()].sort((a, b) => b.monto - a.monto);
    const total = comercial.reduce((a, x) => a + x.monto, 0);
    const cant = comercial.reduce((a, x) => a + x.cantidad, 0);

    if (document.getElementById('anaKpiDescTotal')) document.getElementById('anaKpiDescTotal').textContent = anaMoney(total);
    if (document.getElementById('anaKpiDescCant')) document.getElementById('anaKpiDescCant').textContent = fmt(cant, 0);
    if (document.getElementById('anaKpiDescProm')) document.getElementById('anaKpiDescProm').textContent = anaMoney(cant ? total / cant : 0);

    const pct = m => total ? fmt(m / total * 100, 1) : '0,0';
    const fila = x => `<tr><td><b>${esc(x.motivo)}</b></td><td>${fmt(x.cantidad, 0)}</td><td>${anaMoney(x.monto)}</td>` +
        `<td>${pct(x.monto)}%</td><td>${anaMoney(x.cantidad ? x.monto / x.cantidad : 0)}</td></tr>`;

    const tbody = document.getElementById('anaDescBody');
    if (tbody) {
        if (!comercial.length && !personalCant) {
            tbody.innerHTML = '<tr><td colspan="5" class="empty">No hay descuentos en este rango.</td></tr>';
        } else {
            let visibles = comercial;
            let html = '';
            if (!anaDescExpandido && comercial.length > MAX_MOTIVOS) {
                visibles = comercial.slice(0, MAX_MOTIVOS);
                const resto = comercial.slice(MAX_MOTIVOS);
                const rm = resto.reduce((a, x) => a + x.monto, 0), rc = resto.reduce((a, x) => a + x.cantidad, 0);
                html = visibles.map(fila).join('') +
                    `<tr><td><a href="#" onclick="anaDescExpandido=true;mostrarAnalisisFiltrado();return false;">Otros motivos (${resto.length}) · ver todos</a></td>` +
                    `<td>${fmt(rc, 0)}</td><td>${anaMoney(rm)}</td><td>${pct(rm)}%</td><td>${anaMoney(rc ? rm / rc : 0)}</td></tr>`;
            } else {
                html = visibles.map(fila).join('');
                if (comercial.length > MAX_MOTIVOS) {
                    html += `<tr><td colspan="5"><a href="#" onclick="anaDescExpandido=false;mostrarAnalisisFiltrado();return false;">Ver menos</a></td></tr>`;
                }
            }
            html += `<tr class="total"><td>TOTAL DESCUENTOS</td><td>${fmt(cant, 0)}</td><td>${anaMoney(total)}</td><td>100%</td><td>${anaMoney(cant ? total / cant : 0)}</td></tr>`;
            if (personalCant) {
                html += `<tr><td class="text-muted">Consumo personal / societarios (aparte)</td><td>${fmt(personalCant, 0)}</td><td>${anaMoney(personalMonto)}</td><td></td><td></td></tr>`;
            }
            tbody.innerHTML = html;
        }
    }
    dibujarTorta('chDescTorta', comercial.map(x => ({ nombre: x.motivo, valor: x.monto })), true);
    anaVista.descuentos = comercial.map(x => ({ motivo: x.motivo, personal: false, cantidad: x.cantidad, monto: x.monto }))
        .concat(personalCant ? [{ motivo: 'Consumo personal / societarios', personal: true, cantidad: personalCant, monto: personalMonto }] : []);
}

function renderCategorias(filas) {
    const agg = new Map();
    filas.forEach(f => {
        const x = agg.get(f.categoria) || { categoria: f.categoria, monto: 0, unidades: 0 };
        x.monto += Number(f.monto);
        x.unidades += Number(f.unidades);
        agg.set(f.categoria, x);
    });
    const lista = [...agg.values()].sort((a, b) => b.monto - a.monto);
    const total = lista.reduce((a, x) => a + x.monto, 0);

    const tbody = document.getElementById('anaCatBody');
    if (tbody) {
        if (!lista.length) {
            tbody.innerHTML = '<tr><td colspan="4" class="empty">No hay ventas registradas.</td></tr>';
        } else {
            tbody.innerHTML = lista.map(x =>
                    `<tr><td><b>${esc(x.categoria)}</b></td><td>${fmt(x.unidades, 0)}</td><td>${anaMoney(x.monto)}</td>` +
                    `<td>${total ? fmt(x.monto / total * 100, 1) : '0,0'}%</td></tr>`).join('') +
                `<tr class="total"><td>TOTAL</td><td>${fmt(lista.reduce((a, x) => a + x.unidades, 0), 0)}</td><td>${anaMoney(total)}</td><td>100%</td></tr>`;
        }
    }
    dibujarTorta('chCatMonto', lista.map(x => ({ nombre: x.categoria, valor: x.monto })), true);
    dibujarTorta('chCatCant', lista.map(x => ({ nombre: x.categoria, valor: x.unidades })), false);
    anaVista.categorias = lista;
}

// Filas que llegan: [local, producto, categoria, monto, cantidad]. Se suma por producto entre locales.
function renderTopProductos(filas) {
    const tbody = document.getElementById('anaTopBody');
    if (!tbody) return;
    const agg = new Map();
    filas.forEach(r => {
        const producto = r[1];
        const monto = Number(r[3]);
        const x = agg.get(producto) || { producto, categoria: r[2] || 'Sin categoría', mayor: -Infinity, monto: 0, cantidad: 0 };
        x.monto += monto;
        x.cantidad += Number(r[4]);
        if (monto > x.mayor) { x.mayor = monto; x.categoria = r[2] || 'Sin categoría'; }
        agg.set(producto, x);
    });
    const criterio = document.getElementById('anaTopOrden')?.value || 'unidades';
    const top = [...agg.values()].filter(x => x.cantidad > 0)
        .sort((a, b) => criterio === 'monto' ? b.monto - a.monto : b.cantidad - a.cantidad)
        .slice(0, 15);
    if (!top.length) {
        tbody.innerHTML = '<tr><td colspan="5" class="empty">Sin datos de productos.</td></tr>';
        anaVista.topProductos = [];
        return;
    }
    tbody.innerHTML = top.map((x, i) =>
        `<tr><td>${i + 1}</td><td><b>${esc(x.producto)}</b></td><td>${esc(x.categoria)}</td>` +
        `<td>${fmt(x.cantidad, 0)}</td><td>${anaMoney(x.monto)}</td></tr>`).join('');
    anaVista.topProductos = top.map(x => [x.producto, x.categoria, x.cantidad, x.monto]);
}

// Filas que llegan: [local, canal, monto, tickets]. Se suma por canal entre locales.
function renderCanales(filas) {
    const tbody = document.getElementById('anaCanalesBody');
    if (!tbody) return;
    if (!filas.length) {
        tbody.innerHTML = '<tr><td colspan="4" class="empty">Sin datos de canales.</td></tr>';
        anaVista.canales = [];
        return;
    }
    const agg = new Map();
    filas.forEach(r => {
        const x = agg.get(r[1]) || { canal: r[1], monto: 0, tickets: 0 };
        x.monto += Number(r[2]);
        x.tickets += Number(r[3]);
        agg.set(r[1], x);
    });
    const lista = [...agg.values()].sort((a, b) => b.monto - a.monto);
    const total = lista.reduce((a, x) => a + x.monto, 0);
    const tickets = lista.reduce((a, x) => a + x.tickets, 0);
    tbody.innerHTML = lista.map(x =>
            `<tr><td><b>${esc(x.canal)}</b></td><td>${fmt(x.tickets, 0)}</td><td>${anaMoney(x.monto)}</td>` +
            `<td>${total ? fmt(x.monto / total * 100, 1) : '0,0'}%</td></tr>`).join('') +
        `<tr class="total"><td>TOTAL</td><td>${fmt(tickets, 0)}</td><td>${anaMoney(total)}</td><td>100%</td></tr>`;
    anaVista.canales = lista.map(x => [x.canal, x.tickets, x.monto]);
}

function renderNotasCredito(filas) {
    const tbody = document.getElementById('anaNcBody');
    if (!tbody) return;
    if (!filas.length) {
        tbody.innerHTML = '<tr><td colspan="3" class="empty">No hay notas de crédito registradas.</td></tr>';
        return;
    }
    tbody.innerHTML = filas.map(r =>
        `<tr><td><b>${esc(r[0])}</b></td><td>${fmt(r[1], 0)}</td><td>${anaMoney(r[2])}</td></tr>`
    ).join('');
    anaVista.notasCredito = filas;
}

function renderConsumoPersonal(filas) {
    const tbody = document.getElementById('anaCpBody');
    if (!tbody) return;
    if (!filas.length) {
        tbody.innerHTML = '<tr><td colspan="3" class="empty">No hay registros de consumo personal.</td></tr>';
        return;
    }
    tbody.innerHTML = filas.map(r =>
        `<tr><td><b>${esc(r[0])}</b></td><td>${fmt(r[1], 0)}</td><td>${anaMoney(r[2])}</td></tr>`
    ).join('');
    anaVista.consumoPersonal = filas;
}

function renderHoras(filas) {
    const canvas = document.getElementById('chHoras');
    if (!canvas) return;
    anaCharts.chHoras?.destroy();
    anaCharts.chHoras = null;

    const porHora = new Map();
    filas.forEach(f => {
        const x = porHora.get(f.hora) || { venta: 0, tickets: 0 };
        x.venta += Number(f.venta);
        x.tickets += Number(f.tickets);
        porHora.set(f.hora, x);
    });
    const horasConDatos = [...porHora.keys()].sort((a, b) => a - b);
    anaVista.horas = [];
    if (!horasConDatos.length) return;

    const horas = [];
    for (let h = horasConDatos[0]; h <= horasConDatos[horasConDatos.length - 1]; h++) horas.push(h);
    const venta = horas.map(h => porHora.get(h)?.venta || 0);
    const tickets = horas.map(h => porHora.get(h)?.tickets || 0);
    anaVista.horas = horas.map((h, i) => [h + ' h', venta[i], tickets[i]]);

    anaCharts.chHoras = new Chart(canvas, {
        type: 'bar',
        data: {
            labels: horas.map(h => h + ' h'),
            datasets: [
                { type: 'bar', label: 'Venta', data: venta, backgroundColor: '#44a8af', yAxisID: 'y' },
                { type: 'line', label: 'Tickets', data: tickets, borderColor: '#e36a18', backgroundColor: '#e36a18', yAxisID: 'y1', tension: 0.3 }
            ]
        },
        options: {
            maintainAspectRatio: false,
            interaction: { mode: 'index', intersect: false },
            scales: {
                y: { beginAtZero: true, ticks: { callback: v => '$ ' + fmt(v, 0) } },
                y1: { beginAtZero: true, position: 'right', grid: { drawOnChartArea: false } }
            }
        }
    });
}

function exportarExcelAnalisis() {
    if (!anaVista) {
        mostrarModalSao('No hay datos para exportar.');
        return;
    }
    const wb = XLSX.utils.book_new();
    const hoja = (nombre, cols, filas) => {
        if (filas && filas.length) XLSX.utils.book_append_sheet(wb, XLSX.utils.aoa_to_sheet([cols, ...filas]), nombre);
    };
    hoja('Descuentos', ['Motivo', 'Personal', 'Cantidad', 'Monto'], (anaVista.descuentos || []).map(x => [x.motivo, x.personal ? 'Sí' : 'No', x.cantidad, x.monto]));
    hoja('Categorias', ['Categoría', 'Unidades', 'Monto'], (anaVista.categorias || []).map(x => [x.categoria, x.unidades, x.monto]));
    hoja('Top 15 Productos', ['Producto', 'Categoría', 'Cantidad', 'Monto'], anaVista.topProductos || []);
    hoja('Canales de Venta', ['Canal', 'Tickets', 'Monto'], anaVista.canales || []);
    hoja('Notas de Credito', ['Local', 'Cantidad', 'Monto'], anaVista.notasCredito || []);
    hoja('Consumo Personal', ['Local', 'Cantidad', 'Monto'], anaVista.consumoPersonal || []);
    hoja('Venta por hora', ['Hora', 'Venta', 'Tickets'], anaVista.horas || []);

    XLSX.writeFile(wb, `Analisis_Ventas_SAO_${new Date().toISOString().slice(0, 10)}.xlsx`);
}