/* admin.js - everything on the admin dashboard */

let adminEvents = [];      // all events (so we can fill the edit form)
let editingId = null;      // null = adding a new event, number = editing that event

// ---------------------------------------------------------------- start
async function init() {
    const user = await loadNavbar('admin');
    if (!user || user.role !== 'ADMIN') {
        window.location.href = '/login.html?next=' + encodeURIComponent('/admin.html');
        return;
    }
    loadStats();
    loadEvents();
}

// ---------------------------------------------------------------- tabs
// Only switches which tab is visible (no data loading)
function switchTab(name) {
    document.querySelectorAll('.tab-content').forEach(function (t) { t.classList.remove('active'); });
    document.querySelectorAll('.tab-btn').forEach(function (b) { b.classList.remove('active'); });
    document.getElementById('tab-' + name).classList.add('active');
    document.getElementById('btn-' + name).classList.add('active');
}

// Switches the tab AND loads that tab's data
function showTab(name) {
    switchTab(name);

    if (name === 'dashboard') loadStats();
    if (name === 'events') loadEvents();
    if (name === 'participants') fillEventSelect();
    if (name === 'students') initStudentsTab();
    if (name === 'payments') initPaymentsTab();
}

// ================================================================= DASHBOARD
async function loadStats() {
    document.getElementById('statsGrid').innerHTML = loadingHtml('Loading...');
    try {
        const s = await api('/api/admin/stats');
        document.getElementById('statsGrid').innerHTML =
            statCard(s.totalEvents, 'Total Events') +
            statCard(s.approvedEvents, 'Approved Events') +
            statCard(s.pendingEvents, 'Pending Approval') +
            statCard(s.totalStudents, 'Students') +
            statCard(s.totalRegistrations, 'Registrations') +
            statCard(s.totalAttended, 'Attended');
    } catch (error) {
        showToast(error.message, 'error');
    }
}

function statCard(number, label) {
    return '<div class="card stat-card"><div class="number">' + escapeHtml(number) + '</div><div class="label">' + label + '</div></div>';
}

// ================================================================= EVENTS
async function loadEvents() {
    document.getElementById('eventsTable').innerHTML = loadingHtml('Loading events...');
    try {
        adminEvents = await api('/api/admin/events');

        if (adminEvents.length === 0) {
            document.getElementById('eventsTable').innerHTML = '<p class="empty">No events yet. Click "Add New Event".</p>';
            return;
        }

        let rows = '';
        adminEvents.forEach(function (e) {
            let statusBadge, statusButton = '';
            if (e.status === 'APPROVED') {
                statusBadge = '<span class="badge badge-green">Approved</span>';
                statusButton = '<button class="btn btn-small btn-gray" onclick="changeStatus(' + e.id + ', \'PENDING\')">Unpublish</button>' +
                               '<button class="btn btn-small btn-orange" onclick="cancelEvent(' + e.id + ')">Cancel Event</button>';
            } else if (e.status === 'CANCELLED') {
                statusBadge = '<span class="badge badge-red">Cancelled</span>';
                statusButton = '<button class="btn btn-small btn-green" onclick="changeStatus(' + e.id + ', \'APPROVED\')">Re-open</button>';
            } else {
                statusBadge = '<span class="badge badge-orange">Pending</span>';
                statusButton = '<button class="btn btn-small btn-green" onclick="changeStatus(' + e.id + ', \'APPROVED\')">Approve</button>';
            }

            rows += '<tr>' +
                '<td><b>' + escapeHtml(e.title) + '</b><br><span style="color:#6b7280;font-size:12px">' + escapeHtml(e.category || '') + '</span></td>' +
                '<td>' + formatDate(e.eventDate) + '<br><span style="color:#6b7280;font-size:12px">' + escapeHtml(e.eventTime || '') + '</span></td>' +
                '<td>' + escapeHtml(e.venue) + '</td>' +
                '<td>' + (isPaidEvent(e) ? formatMoney(e.registrationFee) : '<span class="badge badge-green">Free</span>') + '</td>' +
                '<td>' + e.registeredCount + ' / ' + e.maxParticipants + '</td>' +
                '<td>' + statusBadge + '</td>' +
                '<td>' + statusButton +
                    '<button class="btn btn-small" onclick="editEvent(' + e.id + ')">Edit</button>' +
                    '<button class="btn btn-small btn-orange" onclick="viewParticipants(' + e.id + ')">Participants</button>' +
                    '<button class="btn btn-small btn-red" onclick="deleteEvent(' + e.id + ')">Delete</button>' +
                '</td></tr>';
        });

        document.getElementById('eventsTable').innerHTML =
            '<table><thead><tr><th>Event</th><th>Date</th><th>Venue</th><th>Fee</th><th>Seats</th><th>Status</th><th>Actions</th></tr></thead>' +
            '<tbody>' + rows + '</tbody></table>';
    } catch (error) {
        showToast(error.message, 'error');
    }
}

// ---------------------------------------------------------------- add / edit form
function openForm() {
    editingId = null;
    document.getElementById('formTitle').textContent = 'Add New Event';
    document.getElementById('f_title').value = '';
    document.getElementById('f_category').value = 'Technical';
    document.getElementById('f_organizer').value = '';
    document.getElementById('f_date').value = '';
    document.getElementById('f_time').value = '';
    document.getElementById('f_venue').value = '';
    document.getElementById('f_max').value = 100;
    document.getElementById('f_fee').value = 0;
    document.getElementById('f_deadline').value = '';
    document.getElementById('f_description').value = '';
    document.getElementById('eventForm').classList.remove('hidden');
    document.getElementById('f_title').focus();
}

function editEvent(id) {
    const e = adminEvents.find(function (ev) { return ev.id === id; });
    if (!e) return;

    editingId = id;
    document.getElementById('formTitle').textContent = 'Edit Event';
    document.getElementById('f_title').value = e.title || '';
    document.getElementById('f_category').value = e.category || 'Other';
    document.getElementById('f_organizer').value = e.organizer || '';
    document.getElementById('f_date').value = e.eventDate || '';
    document.getElementById('f_time').value = e.eventTime || '';
    document.getElementById('f_venue').value = e.venue || '';
    document.getElementById('f_max').value = e.maxParticipants;
    document.getElementById('f_fee').value = e.registrationFee || 0;
    document.getElementById('f_deadline').value = e.registrationDeadline || '';
    document.getElementById('f_description').value = e.description || '';
    document.getElementById('eventForm').classList.remove('hidden');
    window.scrollTo({ top: 0, behavior: 'smooth' });
}

function closeForm() {
    document.getElementById('eventForm').classList.add('hidden');
    editingId = null;
}

async function saveEvent() {
    const button = document.getElementById('saveEventBtn');
    const title = document.getElementById('f_title').value.trim();
    const venue = document.getElementById('f_venue').value.trim();
    const date = document.getElementById('f_date').value;
    const deadline = document.getElementById('f_deadline').value;
    const fee = parseFloat(document.getElementById('f_fee').value);

    // quick checks in the browser (the server checks again)
    if (!title) { showToast('Event title is required', 'error'); return; }
    if (!date) { showToast('Event date is required', 'error'); return; }
    if (!venue) { showToast('Venue is required', 'error'); return; }
    if (isNaN(fee) || fee < 0) { showToast('Registration fee must be 0 or more', 'error'); return; }
    if (deadline && deadline > date) { showToast('Registration deadline cannot be after the event date', 'error'); return; }

    const eventData = {
        title: title,
        category: document.getElementById('f_category').value,
        organizer: document.getElementById('f_organizer').value,
        eventDate: date,                                   // "2026-12-20"
        eventTime: document.getElementById('f_time').value,
        venue: venue,
        maxParticipants: parseInt(document.getElementById('f_max').value, 10) || 100,
        registrationFee: fee,
        registrationDeadline: deadline || null,
        description: document.getElementById('f_description').value
    };

    setBusy(button, true, 'Saving...');
    try {
        let result;
        if (editingId === null) {
            result = await api('/api/admin/events', { method: 'POST', body: eventData });
        } else {
            result = await api('/api/admin/events/' + editingId, { method: 'PUT', body: eventData });
        }
        showToast(result.message, 'success');
        closeForm();
        loadEvents();
    } catch (error) {
        showToast(error.message, 'error');
    }
    setBusy(button, false);
}

// ---------------------------------------------------------------- approve / cancel / delete
async function changeStatus(id, status) {
    try {
        const result = await api('/api/admin/events/' + id + '/status?value=' + status, { method: 'PUT' });
        showToast(result.message, 'success');
        loadEvents();
    } catch (error) {
        showToast(error.message, 'error');
    }
}

async function cancelEvent(id) {
    if (!confirm('Cancel this event? All registered students will be notified.')) return;
    changeStatus(id, 'CANCELLED');
}

async function deleteEvent(id) {
    if (!confirm('Delete this event? All its registrations will also be deleted.')) return;
    try {
        const result = await api('/api/admin/events/' + id, { method: 'DELETE' });
        showToast(result.message, 'success');
        loadEvents();
    } catch (error) {
        showToast(error.message, 'error');
    }
}

// ================================================================= PARTICIPANTS + ATTENDANCE
async function fillEventSelect() {
    try {
        adminEvents = await api('/api/admin/events');
        const select = document.getElementById('eventSelect');
        const previous = select.value;

        select.innerHTML = '<option value="">-- Choose an event --</option>' +
            adminEvents.map(function (e) {
                return '<option value="' + e.id + '">' + escapeHtml(e.title) + ' (' + formatDate(e.eventDate) + ')</option>';
            }).join('');

        if (previous) select.value = previous;
        loadParticipants();
    } catch (error) {
        showToast(error.message, 'error');
    }
}

// Called by the "Participants" button in the events table
async function viewParticipants(eventId) {
    switchTab('participants');
    await fillEventSelect();
    document.getElementById('eventSelect').value = String(eventId);
    loadParticipants();
}

async function loadParticipants() {
    const eventId = document.getElementById('eventSelect').value;
    const csvLink = document.getElementById('csvLink');
    const summary = document.getElementById('participantSummary');
    const box = document.getElementById('participantsTable');

    if (!eventId) {
        box.innerHTML = '<p class="empty">Select an event above.</p>';
        csvLink.classList.add('hidden');
        summary.textContent = '';
        return;
    }

    try {
        const list = await api('/api/admin/events/' + eventId + '/participants');
        csvLink.href = '/api/admin/events/' + eventId + '/participants/csv';
        csvLink.classList.remove('hidden');

        const present = list.filter(function (p) { return p.attended; }).length;
        summary.textContent = list.length + ' registered  |  ' + present + ' present';

        if (list.length === 0) {
            box.innerHTML = '<p class="empty">No one has registered for this event yet.</p>';
            return;
        }

        let rows = '';
        list.forEach(function (p, index) {
            rows += '<tr>' +
                '<td>' + (index + 1) + '</td>' +
                '<td>' + escapeHtml(p.name) + '</td>' +
                '<td>' + escapeHtml(p.usn) + '</td>' +
                '<td>' + escapeHtml(p.department || '') + '</td>' +
                '<td>' + escapeHtml(p.semester || '') + '</td>' +
                '<td>' + escapeHtml(p.email) + '</td>' +
                '<td>' + (p.amountPaid !== null && p.amountPaid !== undefined ? formatMoney(p.amountPaid) : 'Free') + '</td>' +
                '<td><label style="cursor:pointer"><input type="checkbox" style="width:auto" ' +
                    (p.attended ? 'checked ' : '') +
                    'onchange="toggleAttendance(' + p.registrationId + ', this.checked)"> Present</label></td>' +
                '</tr>';
        });

        box.innerHTML =
            '<table><thead><tr><th>#</th><th>Name</th><th>USN</th><th>Dept</th><th>Sem</th><th>Email</th><th>Fee</th><th>Attendance</th></tr></thead>' +
            '<tbody>' + rows + '</tbody></table>';
    } catch (error) {
        showToast(error.message, 'error');
    }
}

async function toggleAttendance(registrationId, isPresent) {
    try {
        await api('/api/admin/registrations/' + registrationId + '/attendance?present=' + isPresent, { method: 'PUT', silent: true });
    } catch (error) {
        showToast(error.message, 'error');
    }
    loadParticipants();   // refresh the "x present" count
}

// ================================================================= STUDENTS (search + department-wise)
const SEARCH_PATTERN = /^[A-Za-z0-9 .'-]{0,50}$/;
let searchTimer = null;
let studentTabReady = false;
let departments = [];

async function initStudentsTab() {
    try {
        // departments come from the database
        const summary = await api('/api/admin/departments/summary');
        departments = summary;

        const select = document.getElementById('deptFilter');
        const chosen = select.value;
        select.innerHTML = '<option value="">All departments</option>' +
            summary.map(function (d) {
                return '<option value="' + escapeHtml(d.code) + '">' + escapeHtml(d.code) + ' - ' + escapeHtml(d.name) + '</option>';
            }).join('');
        select.value = chosen;

        renderDepartmentCards();
        loadStudents();

        if (!studentTabReady) {
            studentTabReady = true;
            document.getElementById('studentSearch').addEventListener('input', onSearchTyping);
            document.getElementById('studentSearch').addEventListener('keydown', function (e) {
                if (e.key === 'Enter') { hideSuggestions(); loadStudents(); }
                if (e.key === 'Escape') hideSuggestions();
            });
            document.getElementById('deptFilter').addEventListener('change', function () { renderDepartmentCards(); loadStudents(); });
            document.getElementById('semFilter').addEventListener('change', loadStudents);
            document.addEventListener('click', function (e) {
                if (!e.target.closest('.search-wrap')) hideSuggestions();
            });
        }
    } catch (error) {
        showToast(error.message, 'error');
    }
}

function renderDepartmentCards() {
    const selected = document.getElementById('deptFilter').value;
    const total = departments.reduce(function (sum, d) { return sum + d.studentCount; }, 0);

    let html = '<button class="dept-card' + (selected === '' ? ' active' : '') + '" onclick="pickDepartment(\'\')">' +
        '<div class="code">ALL</div><div class="count">' + total + '</div><div class="dname">All departments</div></button>';

    departments.forEach(function (d) {
        html += '<button class="dept-card' + (selected === d.code ? ' active' : '') + '" onclick="pickDepartment(\'' + escapeHtml(d.code) + '\')">' +
            '<div class="code">' + escapeHtml(d.code) + '</div><div class="count">' + d.studentCount + '</div>' +
            '<div class="dname">' + escapeHtml(d.name) + '</div></button>';
    });
    document.getElementById('deptCards').innerHTML = html;
}

function pickDepartment(code) {
    document.getElementById('deptFilter').value = code;
    renderDepartmentCards();
    loadStudents();
}

// Real-time search: wait 300 ms after the last key press, then ask the server
function onSearchTyping() {
    const input = document.getElementById('studentSearch');
    const error = document.getElementById('searchError');
    const text = input.value.trim();

    if (!SEARCH_PATTERN.test(text)) {
        error.textContent = 'Only letters, numbers, spaces, dot, hyphen and apostrophe are allowed.';
        hideSuggestions();
        return;
    }
    error.textContent = '';

    clearTimeout(searchTimer);
    searchTimer = setTimeout(function () {
        loadSuggestions(text);
        loadStudents();
    }, 300);
}

async function loadSuggestions(text) {
    if (text.length < 2) { hideSuggestions(); return; }
    try {
        const list = await api('/api/admin/students/suggest?q=' + encodeURIComponent(text), { silent: true });
        const box = document.getElementById('suggestBox');
        if (list.length === 0) {
            box.innerHTML = '<div class="suggest-none">No student found</div>';
        } else {
            box.innerHTML = list.map(function (s) {
                return '<div class="suggest-item" onmousedown="pickSuggestion(\'' + escapeHtml(s.usn) + '\')">' +
                    '<b>' + escapeHtml(s.name) + '</b> <small>' + escapeHtml(s.usn) + ' &middot; ' +
                    escapeHtml(s.departmentCode) + ' &middot; Sem ' + escapeHtml(s.semester) + '</small></div>';
            }).join('');
        }
        box.classList.remove('hidden');
    } catch (error) {
        hideSuggestions();
    }
}

function pickSuggestion(usn) {
    document.getElementById('studentSearch').value = usn;
    hideSuggestions();
    loadStudents();
}

function hideSuggestions() {
    document.getElementById('suggestBox').classList.add('hidden');
}

function clearStudentFilters() {
    document.getElementById('studentSearch').value = '';
    document.getElementById('searchError').textContent = '';
    document.getElementById('deptFilter').value = '';
    document.getElementById('semFilter').value = '';
    hideSuggestions();
    renderDepartmentCards();
    loadStudents();
}

// Fetches the students from the database using the search text + department + semester
async function loadStudents() {
    const text = document.getElementById('studentSearch').value.trim();
    const dept = document.getElementById('deptFilter').value;
    const sem = document.getElementById('semFilter').value;
    const box = document.getElementById('studentsTable');
    const count = document.getElementById('studentCount');

    if (!SEARCH_PATTERN.test(text)) return;     // invalid text: the error message is already shown

    let url = '/api/admin/students?q=' + encodeURIComponent(text);
    if (dept) url += '&department=' + encodeURIComponent(dept);
    if (sem) url += '&semester=' + encodeURIComponent(sem);

    box.innerHTML = loadingHtml('Searching...');
    try {
        const list = await api(url, { silent: true });
        const filtersUsed = text || dept || sem;

        count.textContent = list.length === 0 ? '' :
            'Showing ' + list.length + ' student' + (list.length === 1 ? '' : 's') +
            (dept ? ' in ' + dept : '') + (sem ? ', semester ' + sem : '');

        if (list.length === 0) {
            box.innerHTML = '<p class="empty">' + (filtersUsed
                ? 'No student found for your search / filters.'
                : 'No students have signed up yet.') + '</p>';
            return;
        }

        let rows = '';
        list.forEach(function (s, index) {
            rows += '<tr>' +
                '<td>' + (index + 1) + '</td>' +
                '<td>' + escapeHtml(s.name) + '</td>' +
                '<td>' + escapeHtml(s.usn) + '</td>' +
                '<td><span class="badge">' + escapeHtml(s.departmentCode) + '</span></td>' +
                '<td>' + escapeHtml(s.semester) + '</td>' +
                '<td>' + escapeHtml(s.email) + '</td>' +
                '<td>' + escapeHtml(s.phone || '—') + '</td>' +
                '<td>' + s.totalRegistrations + '</td>' +
                '<td><button class="btn btn-small btn-red" onclick="deleteStudent(' + s.id + ')">Delete</button></td>' +
                '</tr>';
        });
        box.innerHTML =
            '<table><thead><tr><th>#</th><th>Name</th><th>USN</th><th>Department</th><th>Semester</th><th>Email</th><th>Phone</th><th>Events</th><th>Actions</th></tr></thead>' +
            '<tbody>' + rows + '</tbody></table>';
    } catch (error) {
        box.innerHTML = '<div class="alert alert-error">' + escapeHtml(error.message) + '</div>';
    }
}

async function deleteStudent(id) {
    if (!confirm('Delete this student? Their account, registrations, payments, certificates, and notifications will also be deleted.')) return;
    try {
        const result = await api('/api/admin/students/' + id, { method: 'DELETE' });
        showToast(result.message, 'success');
        initStudentsTab();
    } catch (error) {
        showToast(error.message, 'error');
    }
}

// ================================================================= PAYMENTS
async function initPaymentsTab() {
    try {
        adminEvents = await api('/api/admin/events');
        const select = document.getElementById('payEventFilter');
        const chosen = select.value;
        select.innerHTML = '<option value="">All events</option>' +
            adminEvents.filter(isPaidEvent).map(function (e) {
                return '<option value="' + e.id + '">' + escapeHtml(e.title) + '</option>';
            }).join('');
        select.value = chosen;
    } catch (error) {
        showToast(error.message, 'error');
    }
    loadPayments();
}

async function loadPayments() {
    const status = document.getElementById('payStatusFilter').value;
    const eventId = document.getElementById('payEventFilter').value;
    const box = document.getElementById('paymentsTable');
    box.innerHTML = loadingHtml('Loading payments...');

    let url = '/api/admin/payments?';
    if (status) url += 'status=' + encodeURIComponent(status) + '&';
    if (eventId) url += 'eventId=' + encodeURIComponent(eventId);

    try {
        const results = await Promise.all([api(url, { silent: true }), api('/api/admin/payments/summary', { silent: true })]);
        const list = results[0];
        const s = results[1];

        document.getElementById('paymentStats').innerHTML =
            statCard(formatMoney(s.totalCollected), 'Total collected') +
            statCard(s.successCount, 'Successful') +
            statCard(s.pendingCount, 'Pending') +
            statCard(s.failedCount, 'Failed');

        if (list.length === 0) {
            box.innerHTML = '<p class="empty">No payments found.</p>';
            return;
        }

        let rows = '';
        list.forEach(function (p) {
            let badge = '<span class="badge badge-orange">Pending</span>';
            if (p.status === 'SUCCESS') badge = '<span class="badge badge-green">Successful</span>';
            if (p.status === 'FAILED') badge = '<span class="badge badge-red">Failed</span>';

            rows += '<tr>' +
                '<td>' + escapeHtml(p.createdAt) + '</td>' +
                '<td>' + escapeHtml(p.studentName) + '<br><span style="font-size:12px;color:#6b7280">' + escapeHtml(p.usn) + '</span></td>' +
                '<td>' + escapeHtml(p.eventTitle) + '</td>' +
                '<td><b>' + formatMoney(p.amount) + '</b></td>' +
                '<td>' + badge + (p.failureReason ? '<br><span style="font-size:12px;color:#991b1b">' + escapeHtml(p.failureReason) + '</span>' : '') + '</td>' +
                '<td class="mono">' + escapeHtml(p.orderId) + '</td>' +
                '<td class="mono">' + escapeHtml(p.paymentId || '—') + '</td>' +
                '</tr>';
        });
        box.innerHTML =
            '<table><thead><tr><th>Date</th><th>Student</th><th>Event</th><th>Amount</th><th>Status</th><th>Order ID</th><th>Payment ID</th></tr></thead>' +
            '<tbody>' + rows + '</tbody></table>';
    } catch (error) {
        box.innerHTML = '<div class="alert alert-error">' + escapeHtml(error.message) + '</div>';
    }
}

init();
