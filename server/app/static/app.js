/**
 * UNCLE Enforcement Command Center — Application Controller
 * Synchronized with backend REST APIs & WebSocket telemetry gateway.
 * Zero mock data. Pure live state management with dual-theme support.
 */

// -------------------------------------------------------------
// 1. Global Application State
// -------------------------------------------------------------
const state = {
    token: null,
    user: null,
    activeView: 'overview',
    map: null,
    markers: [],
    chart: null,
    currentViolationId: null,
    theme: 'dark'
};

// -------------------------------------------------------------
// 2. Centralized API Client
// -------------------------------------------------------------
const API = {
    headers() {
        const headers = { 'Content-Type': 'application/json' };
        if (state.token) {
            headers['Authorization'] = `Bearer ${state.token}`;
        }
        return headers;
    },

    async request(url, options = {}) {
        options.headers = { ...this.headers(), ...options.headers };
        try {
            const response = await fetch(url, options);
            if (!response.ok) {
                const errData = await response.json().catch(() => ({}));
                throw new Error(errData.detail || `Request failed (${response.status})`);
            }
            return await response.json();
        } catch (error) {
            console.error(`API Error on ${url}:`, error);
            throw error;
        }
    }
};

// Helper to map S3 MinIO URLs to internal HTTP Proxy endpoint
function getProxyUrl(rawUrl) {
    if (!rawUrl) return '';
    try {
        const urlObj = new URL(rawUrl);
        const parts = urlObj.pathname.split('/').filter(Boolean);
        if (parts.length > 1) {
            const objectPath = parts.slice(1).join('/');
            return `/api/v1/admin/evidence/${objectPath}`;
        }
    } catch (e) {
        return `/api/v1/admin/evidence/${rawUrl}`;
    }
    return rawUrl;
}

// -------------------------------------------------------------
// 3. Theme Management Engine
// -------------------------------------------------------------
class ThemeManager {
    static init() {
        const savedTheme = localStorage.getItem('uncle_theme');
        if (savedTheme) {
            state.theme = savedTheme;
        } else if (window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches) {
            state.theme = 'light';
        } else {
            state.theme = 'dark';
        }
        ThemeManager.applyTheme();

        // Listen to system preference changes
        window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', e => {
            if (!localStorage.getItem('uncle_theme')) {
                state.theme = e.matches ? 'dark' : 'light';
                ThemeManager.applyTheme();
            }
        });
    }

    static applyTheme() {
        document.documentElement.setAttribute('data-theme', state.theme);
        const themeBtn = document.getElementById('theme-toggle-btn');
        if (themeBtn) {
            const icon = themeBtn.querySelector('.theme-icon');
            const text = themeBtn.querySelector('.theme-text');
            if (state.theme === 'light') {
                if (icon) icon.textContent = '☀️';
                if (text) text.textContent = 'Light Mode';
            } else {
                if (icon) icon.textContent = '🌙';
                if (text) text.textContent = 'Dark Mode';
            }
        }

        // Re-render chart colors if active
        if (state.chart) {
            const textColor = state.theme === 'light' ? '#64748b' : '#94a3b8';
            state.chart.options.plugins.legend.labels.color = textColor;
            state.chart.update();
        }
    }

    static toggle() {
        state.theme = state.theme === 'light' ? 'dark' : 'light';
        localStorage.setItem('uncle_theme', state.theme);
        ThemeManager.applyTheme();
    }
}

// -------------------------------------------------------------
// 4. Application Boot & Event Initialization
// -------------------------------------------------------------
async function initApp() {
    ThemeManager.init();
    setupEventListeners();
    await authenticateSession();
    switchView('overview');
}

async function authenticateSession() {
    // Attempt session validation with backend
    try {
        const profile = await API.request('/api/v1/auth/me');
        state.user = profile;
    } catch (e) {
        // Fallback profile representation if auth is bypassed in dev mode
        state.user = { username: 'Operator', role: 'Enforcement Officer' };
    }
}

function setupEventListeners() {
    // Theme Switcher Button
    const themeBtn = document.getElementById('theme-toggle-btn');
    if (themeBtn) {
        themeBtn.addEventListener('click', () => ThemeManager.toggle());
    }

    // Sidebar View Routing
    document.querySelectorAll('.nav-item').forEach(btn => {
        btn.addEventListener('click', () => {
            const targetView = btn.getAttribute('data-view');
            if (targetView) {
                switchView(targetView);
            }
        });
    });

    // Refresh Buttons
    const refreshDevicesBtn = document.getElementById('refresh-devices-btn');
    if (refreshDevicesBtn) {
        refreshDevicesBtn.addEventListener('click', loadDevices);
    }
    const refreshFeedBtn = document.getElementById('refresh-feed-btn');
    if (refreshFeedBtn) {
        refreshFeedBtn.addEventListener('click', loadOverview);
    }

    // Violation Filter Listeners
    const filterType = document.getElementById('filter-type');
    if (filterType) filterType.addEventListener('change', loadViolations);
    const filterStatus = document.getElementById('filter-status');
    if (filterStatus) filterStatus.addEventListener('change', loadViolations);
    const exportViolationsBtn = document.getElementById('btn-export-violations');
    if (exportViolationsBtn) {
        exportViolationsBtn.addEventListener('click', exportViolations);
    }

    // Evidence Modal Controls
    const closeModalBtn = document.getElementById('close-modal-btn');
    if (closeModalBtn) closeModalBtn.addEventListener('click', closeModal);

    window.addEventListener('click', (e) => {
        const modal = document.getElementById('details-modal');
        if (e.target === modal) closeModal();
    });

    // Modal Media Tab Switching
    document.querySelectorAll('.tab-btn').forEach(btn => {
        btn.addEventListener('click', () => {
            document.querySelectorAll('.tab-btn').forEach(b => b.classList.remove('active'));
            document.querySelectorAll('.tab-content').forEach(c => c.classList.remove('active'));

            btn.classList.add('active');
            const targetTab = btn.getAttribute('data-tab');
            const targetContent = document.getElementById(`tab-${targetTab}`);
            if (targetContent) targetContent.classList.add('active');
        });
    });

    // Citation Decision Action Buttons
    const approveBtn = document.getElementById('btn-approve-viol');
    if (approveBtn) approveBtn.addEventListener('click', () => handleValidationDecision(true));
    const rejectBtn = document.getElementById('btn-reject-viol');
    if (rejectBtn) rejectBtn.addEventListener('click', () => handleValidationDecision(false));
}

// -------------------------------------------------------------
// 5. Router Engine & View Switching
// -------------------------------------------------------------
function switchView(viewName) {
    state.activeView = viewName;

    // Update Sidebar Navigation highlights
    document.querySelectorAll('.nav-item').forEach(btn => {
        if (btn.getAttribute('data-view') === viewName) {
            btn.classList.add('active');
        } else {
            btn.classList.remove('active');
        }
    });

    // Toggle active dashboard view sections
    document.querySelectorAll('.dashboard-view').forEach(view => {
        if (view.id === `view-${viewName}`) {
            view.classList.add('active');
        } else {
            view.classList.remove('active');
        }
    });

    // Update Header Titles
    const titleMap = {
        'overview': { title: 'Dashboard Overview', subtitle: 'Real-time traffic enforcement intelligence' },
        'devices': { title: 'Enforcement Devices Directory', subtitle: 'Edge camera nodes, status monitoring, and access management' },
        'violations': { title: 'Infractions Evidence Directory', subtitle: 'Captured citations, AI verification, and evidence review' }
    };

    const viewMeta = titleMap[viewName] || { title: 'UNCLE Command Center', subtitle: 'Traffic Enforcement Platform' };
    document.getElementById('view-title').textContent = viewMeta.title;
    document.getElementById('view-subtitle').textContent = viewMeta.subtitle;

    // Trigger View Data Loading
    if (viewName === 'overview') {
        loadOverview();
    } else if (viewName === 'devices') {
        loadDevices();
    } else if (viewName === 'violations') {
        loadViolations();
    }
}

// -------------------------------------------------------------
// 6. View Logic: Overview (Stats, Map, Stream Feed, Analytics)
// -------------------------------------------------------------
async function loadOverview() {
    try {
        const stats = await API.request('/api/v1/admin/stats');

        // Render authentic metrics counters
        document.getElementById('stat-devices').textContent = stats.active_devices ?? 0;
        document.getElementById('stat-violations').textContent = stats.total_violations ?? 0;
        document.getElementById('stat-unvalidated').textContent = stats.unvalidated_violations ?? 0;
        document.getElementById('stat-frames').textContent = stats.processed_frames ?? 0;

        // Render dynamic feed stream
        renderRecentFeed(stats.recent_violations || []);

        // Render analytics doughnut chart
        renderChart(stats.violations_by_type || {});

        // Render geographic Leaflet map
        await renderMap();

    } catch (err) {
        console.error('Failed to load dashboard overview stats:', err);
    }
}

function renderRecentFeed(violations) {
    const feedContainer = document.getElementById('recent-feed');
    if (!feedContainer) return;
    feedContainer.innerHTML = '';

    if (!violations || violations.length === 0) {
        feedContainer.innerHTML = `
            <div class="empty-state">
                <span class="empty-state-icon">🛡️</span>
                <p>No recent infractions recorded in database.</p>
            </div>
        `;
        return;
    }

    violations.forEach(v => {
        const timeStr = v.timestamp ? new Date(v.timestamp).toLocaleString() : 'N/A';
        const isValStr = v.is_validated ? 'Validated' : 'Pending Review';
        const valClass = v.is_validated ? 'badge active' : 'badge unvalidated';
        const confPercent = Math.round((v.confidence || 0) * 100);

        const item = document.createElement('div');
        item.className = 'feed-item';
        item.innerHTML = `
            <div class="feed-details">
                <span class="feed-title">${v.violation_type} (${v.plate_number || 'No Plate'})</span>
                <span class="feed-meta">Device: ${v.device_id} | ${timeStr}</span>
                <span class="feed-conf">AI Confidence: ${confPercent}% | <span class="${valClass}">${isValStr}</span></span>
            </div>
            <button class="btn-action-sm view">Details</button>
        `;

        const detailsBtn = item.querySelector('.btn-action-sm.view');
        if (detailsBtn) {
            detailsBtn.addEventListener('click', (e) => {
                e.stopPropagation();
                openModal(v.id);
            });
        }
        item.addEventListener('click', () => openModal(v.id));

        feedContainer.appendChild(item);
    });
}

function renderChart(typeStats) {
    const chartCanvas = document.getElementById('type-chart');
    if (!chartCanvas) return;
    const ctx = chartCanvas.getContext('2d');

    const labels = Object.keys(typeStats || {});
    const data = Object.values(typeStats || {});

    if (labels.length === 0) {
        labels.push('No Infractions');
        data.push(0);
    }

    if (state.chart) {
        state.chart.destroy();
    }

    const textColor = state.theme === 'light' ? '#64748b' : '#94a3b8';

    state.chart = new Chart(ctx, {
        type: 'doughnut',
        data: {
            labels: labels,
            datasets: [{
                data: data,
                backgroundColor: [
                    '#ef4444', '#3b82f6', '#f97316', '#10b981', '#8b5cf6', '#f472b6'
                ],
                borderWidth: 2,
                borderColor: state.theme === 'light' ? '#ffffff' : '#1e293b'
            }]
        },
        options: {
            responsive: true,
            maintainAspectRatio: false,
            plugins: {
                legend: {
                    position: 'right',
                    labels: {
                        color: textColor,
                        font: { family: 'Outfit', size: 13, weight: '600' },
                        padding: 16
                    }
                }
            },
            cutout: '70%'
        }
    });
}

async function renderMap() {
    if (!window.L) return;

    const mapElement = document.getElementById('violation-map');
    if (!mapElement) return;

    if (!state.map) {
        state.map = L.map('violation-map').setView([12.9716, 77.5946], 12);
        L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
            maxZoom: 19,
            attribution: '&copy; OpenStreetMap'
        }).addTo(state.map);
    }

    // Clear existing markers
    state.markers.forEach(marker => state.map.removeLayer(marker));
    state.markers = [];

    try {
        const violations = await API.request('/api/v1/admin/violations?limit=50');

        let validLocations = [];
        violations.forEach(v => {
            if (v.latitude && v.longitude) {
                validLocations.push(v);

                const marker = L.circleMarker([v.latitude, v.longitude], {
                    radius: 8,
                    fillColor: '#ef4444',
                    color: '#ffffff',
                    weight: 2,
                    opacity: 0.9,
                    fillOpacity: 0.75
                }).addTo(state.map);

                const timeStr = v.timestamp ? new Date(v.timestamp).toLocaleString() : 'N/A';
                const popupContent = `
                    <div style="font-family:'Outfit', sans-serif; padding:4px;">
                        <h4 style="margin:0 0 4px 0; color:#1e293b; font-size:0.95rem; font-weight:700;">${v.violation_type}</h4>
                        <p style="margin:0 0 8px 0; font-size:0.8rem; color:#64748b;">Plate: <strong>${v.plate_number || 'N/A'}</strong><br>Time: ${timeStr}</p>
                        <button onclick="openModal(${v.id})" style="width:100%; background:#78BCC4; color:#ffffff; border:none; padding:6px 0; border-radius:6px; font-weight:700; cursor:pointer;">View Evidence</button>
                    </div>
                `;
                marker.bindPopup(popupContent);
                state.markers.push(marker);
            }
        });

        if (validLocations.length > 0) {
            const bounds = L.latLngBounds(validLocations.map(l => [l.latitude, l.longitude]));
            state.map.fitBounds(bounds, { padding: [30, 30] });
        }
    } catch (e) {
        console.error('Failed to update Leaflet map markers:', e);
    }
}

window.openModal = openModal;

// -------------------------------------------------------------
// 7. View Logic: Devices Management
// -------------------------------------------------------------
async function loadDevices() {
    const tableBody = document.getElementById('devices-table-body');
    if (!tableBody) return;
    tableBody.innerHTML = '<tr><td colspan="6" class="empty-state"><span class="skeleton-text"></span> Loading devices...</td></tr>';

    try {
        const devices = await API.request('/api/v1/devices');
        tableBody.innerHTML = '';

        if (!devices || devices.length === 0) {
            tableBody.innerHTML = `
                <tr>
                    <td colspan="6" class="empty-state">
                        <span class="empty-state-icon">📱</span>
                        <p>No enforcement devices currently registered in system.</p>
                    </td>
                </tr>
            `;
            return;
        }

        devices.forEach(d => {
            const regTime = d.registered_at ? new Date(d.registered_at).toLocaleString() : 'N/A';
            const activityTime = d.last_activity ? new Date(d.last_activity).toLocaleString() : 'N/A';

            let badgeClass = 'badge';
            if (d.status === 'active') badgeClass += ' active';
            else if (d.status === 'blocked') badgeClass += ' blocked';
            else badgeClass += ' unvalidated';

            const row = document.createElement('tr');
            row.innerHTML = `
                <td><span class="text-highlight">${d.id}</span></td>
                <td><strong>${d.name}</strong></td>
                <td>${regTime}</td>
                <td>${activityTime}</td>
                <td><span class="${badgeClass}">${d.status}</span></td>
                <td>
                    ${d.status === 'active'
                        ? `<button class="btn-action-sm block">Block Access</button>`
                        : `<button class="btn-action-sm activate">Activate Device</button>`
                    }
                </td>
            `;

            const actionBtn = row.querySelector('.btn-action-sm');
            if (actionBtn) {
                actionBtn.addEventListener('click', async () => {
                    const targetStatus = d.status === 'active' ? 'blocked' : 'active';
                    try {
                        await API.request(`/api/v1/devices/${d.id}/status`, {
                            method: 'PUT',
                            body: JSON.stringify({ status: targetStatus })
                        });
                        loadDevices();
                    } catch (err) {
                        alert(`Device status update failed: ${err.message}`);
                    }
                });
            }

            tableBody.appendChild(row);
        });
    } catch (err) {
        tableBody.innerHTML = `<tr><td colspan="6" class="empty-state" style="color:var(--accent-red)">Failed to load devices: ${err.message}</td></tr>`;
    }
}

// -------------------------------------------------------------
// 8. View Logic: Infractions Directory
// -------------------------------------------------------------
async function loadViolations() {
    const tableBody = document.getElementById('violations-table-body');
    if (!tableBody) return;
    tableBody.innerHTML = '<tr><td colspan="8" class="empty-state"><span class="skeleton-text"></span> Loading infraction records...</td></tr>';

    const typeFilter = document.getElementById('filter-type')?.value;
    const statusFilter = document.getElementById('filter-status')?.value;

    let url = '/api/v1/admin/violations?limit=100';
    if (typeFilter) {
        url += `&violation_type=${encodeURIComponent(typeFilter)}`;
    }
    if (statusFilter) {
        const isVal = statusFilter === 'validated';
        url += `&is_validated=${isVal}`;
    }

    try {
        const violations = await API.request(url);
        tableBody.innerHTML = '';

        if (!violations || violations.length === 0) {
            tableBody.innerHTML = `
                <tr>
                    <td colspan="8" class="empty-state">
                        <span class="empty-state-icon">🚨</span>
                        <p>No matching infractions found in evidence directory.</p>
                    </td>
                </tr>
            `;
            return;
        }

        violations.forEach(v => {
            const timeStr = v.timestamp ? new Date(v.timestamp).toLocaleString() : 'N/A';
            const isValStr = v.is_validated ? 'Validated' : 'Pending Review';
            const valClass = v.is_validated ? 'badge active' : 'badge unvalidated';
            const confPercent = Math.round((v.confidence || 0) * 100);

            const row = document.createElement('tr');
            row.innerHTML = `
                <td>#${v.id}</td>
                <td>${timeStr}</td>
                <td><span class="text-highlight">${v.device_id}</span></td>
                <td><span class="badge blue">${v.violation_type}</span></td>
                <td><strong>${confPercent}%</strong></td>
                <td><span class="text-highlight">${v.plate_number || 'No Plate'}</span></td>
                <td><span class="${valClass}">${isValStr}</span></td>
                <td><button class="btn-action-sm view">Review Evidence</button></td>
            `;

            const viewBtn = row.querySelector('.btn-action-sm.view');
            if (viewBtn) {
                viewBtn.addEventListener('click', () => openModal(v.id));
            }

            tableBody.appendChild(row);
        });
    } catch (err) {
        tableBody.innerHTML = `<tr><td colspan="8" class="empty-state" style="color:var(--accent-red)">Failed to load infractions: ${err.message}</td></tr>`;
    }
}

// -------------------------------------------------------------
// 9. Details & Evidence Modal Controller
// -------------------------------------------------------------
async function openModal(violationId) {
    state.currentViolationId = violationId;
    const modal = document.getElementById('details-modal');
    if (!modal) return;
    modal.classList.add('active');

    // Reset fields to loading state
    document.getElementById('modal-viol-id').textContent = violationId;
    document.getElementById('modal-viol-type').textContent = 'Loading...';
    document.getElementById('modal-confidence').textContent = '...';
    document.getElementById('modal-plate').textContent = '...';
    document.getElementById('modal-device').textContent = '...';
    document.getElementById('modal-time').textContent = '...';
    document.getElementById('modal-gps').textContent = '...';

    const cropVehicle = document.getElementById('crop-vehicle');
    if (cropVehicle) cropVehicle.src = '';
    const cropPlate = document.getElementById('crop-plate');
    if (cropPlate) cropPlate.src = '';
    const imgAnnotated = document.getElementById('img-annotated');
    if (imgAnnotated) imgAnnotated.src = '';
    const imgOriginal = document.getElementById('img-original');
    if (imgOriginal) imgOriginal.src = '';

    const approveBtn = document.getElementById('btn-approve-viol');
    const rejectBtn = document.getElementById('btn-reject-viol');
    if (approveBtn) approveBtn.disabled = true;
    if (rejectBtn) rejectBtn.disabled = true;

    try {
        const v = await API.request(`/api/v1/admin/violations/${violationId}`);

        document.getElementById('modal-viol-type').textContent = v.violation_type;
        document.getElementById('modal-confidence').textContent = `${Math.round((v.confidence || 0) * 100)}%`;
        document.getElementById('modal-plate').textContent = v.plate_number || 'N/A';
        document.getElementById('modal-device').textContent = v.device_id;
        document.getElementById('modal-time').textContent = v.timestamp ? new Date(v.timestamp).toLocaleString() : 'N/A';
        document.getElementById('modal-gps').textContent = (v.latitude && v.longitude) ? `${v.latitude.toFixed(6)}, ${v.longitude.toFixed(6)}` : 'N/A';

        const statusPill = document.getElementById('modal-status-pill');
        if (statusPill) {
            statusPill.textContent = v.is_validated ? 'Validated Citation' : 'Pending Verification';
            statusPill.className = v.is_validated ? 'badge active' : 'badge unvalidated';
        }

        if (approveBtn && rejectBtn) {
            if (v.is_validated) {
                approveBtn.style.opacity = '0.5';
                approveBtn.textContent = 'Citation Issued (Validated)';
                rejectBtn.style.opacity = '1';
                rejectBtn.textContent = 'Revoke & Reject Infraction';
            } else {
                approveBtn.style.opacity = '1';
                approveBtn.textContent = 'Approve & Issue Citation';
                rejectBtn.style.opacity = '0.5';
                rejectBtn.textContent = 'Reject Infraction';
            }
            approveBtn.disabled = false;
            rejectBtn.disabled = false;
        }

        // Render Evidence Images via internal HTTP Proxy
        if (v.evidence) {
            if (cropVehicle) cropVehicle.src = getProxyUrl(v.evidence.vehicle_crop_url);
            if (cropPlate) cropPlate.src = getProxyUrl(v.evidence.plate_crop_url);
            if (imgAnnotated) imgAnnotated.src = getProxyUrl(v.evidence.annotated_frame_url);
            if (imgOriginal) imgOriginal.src = getProxyUrl(v.evidence.original_frame_url);
        } else {
            const missingHtml = `<div class="empty-state"><span class="empty-state-icon">📷</span><p>Evidence assets not attached to this record.</p></div>`;
            const tabAnn = document.getElementById('tab-annotated');
            if (tabAnn) tabAnn.innerHTML = missingHtml;
            const tabOrig = document.getElementById('tab-original');
            if (tabOrig) tabOrig.innerHTML = missingHtml;
        }

    } catch (err) {
        alert(`Failed to load infraction evidence: ${err.message}`);
        closeModal();
    }
}

function closeModal() {
    const modal = document.getElementById('details-modal');
    if (modal) modal.classList.remove('active');
    state.currentViolationId = null;
}

async function handleValidationDecision(isApprove) {
    if (!state.currentViolationId) return;

    try {
        await API.request(`/api/v1/admin/violations/${state.currentViolationId}/validate?is_validated=${isApprove}`, {
            method: 'POST'
        });

        closeModal();

        if (state.activeView === 'overview') {
            loadOverview();
        } else if (state.activeView === 'violations') {
            loadViolations();
        }
    } catch (err) {
        alert(`Failed to update infraction status: ${err.message}`);
    }
}

async function downloadFile(url, filename) {
    const headers = {};
    if (state.token) {
        headers['Authorization'] = `Bearer ${state.token}`;
    }
    headers['ngrok-skip-browser-warning'] = 'true';

    try {
        const response = await fetch(url, { headers });
        if (!response.ok) {
            throw new Error(`Failed to download file (${response.status})`);
        }
        const blob = await response.blob();
        const downloadUrl = window.URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = downloadUrl;
        link.download = filename;
        document.body.appendChild(link);
        link.click();
        document.body.removeChild(link);
        window.URL.revokeObjectURL(downloadUrl);
    } catch (error) {
        console.error('File download error:', error);
        alert(`Failed to download export file: ${error.message}`);
    }
}

async function exportViolations() {
    const typeFilter = document.getElementById('filter-type')?.value;
    const statusFilter = document.getElementById('filter-status')?.value;

    let url = '/api/v1/admin/violations/export?';
    if (typeFilter) {
        url += `violation_type=${encodeURIComponent(typeFilter)}&`;
    }
    if (statusFilter) {
        const isVal = statusFilter === 'validated';
        url += `is_validated=${isVal}&`;
    }

    await downloadFile(url, `traffic_guard_evidence_export_${Date.now()}.zip`);
}

// Boot Client Application when DOM is ready
window.addEventListener('DOMContentLoaded', initApp);
