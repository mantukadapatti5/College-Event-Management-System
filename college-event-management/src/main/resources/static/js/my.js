/* my.js - the student's registrations: cancel and certificate */

async function init() {
    document.getElementById('tableArea').innerHTML = loadingHtml('Loading your registrations...');
    const user = await loadNavbar('my');
    if (!user) {
        window.location.href = '/login.html?next=' + encodeURIComponent('/my-registrations.html');
        return;
    }
    if (user.role !== 'STUDENT') {
        document.getElementById('tableArea').innerHTML = '<p class="empty">Only students have registrations.</p>';
        return;
    }
    loadRegistrations();
}

async function loadRegistrations() {
    try {
        const list = await api('/api/registrations/my');
        if (list.length === 0) {
            document.getElementById('tableArea').innerHTML =
                '<p class="empty">You have not registered for any event yet. <a href="/index.html">Browse events</a></p>';
            return;
        }

        let rows = '';
        list.forEach(function (r) {
            const over = isPast(r.eventDate);
            const cancelled = r.eventStatus === 'CANCELLED';

            let status;
            if (cancelled) status = '<span class="badge badge-red">Cancelled</span>';
            else if (over) status = '<span class="badge badge-gray">Completed</span>';
            else status = '<span class="badge badge-green">Upcoming</span>';

            let attendance;
            if (r.attended) attendance = '<span class="badge badge-green">Present</span>';
            else if (over && !cancelled) attendance = '<span class="badge badge-red">Absent</span>';
            else attendance = '—';

            const fee = r.amountPaid !== null && r.amountPaid !== undefined
                ? '<b>' + formatMoney(r.amountPaid) + '</b><br><span class="mono">' + escapeHtml(r.paymentRef || '') + '</span>'
                : 'Free';

            let action = '';
            if (r.attended) {
                action = '<a class="btn btn-small btn-green" href="/certificate.html?id=' + r.id + '">🏆 Certificate</a>' +
                         '<a class="btn btn-small btn-gray" href="/api/registrations/' + r.id + '/certificate/pdf">⬇ PDF</a>';
            } else if (!over && !cancelled && (r.amountPaid === null || r.amountPaid === undefined)) {
                action = '<button class="btn btn-small btn-red" onclick="cancelRegistration(' + r.id + ')">Cancel</button>';
            } else if (!over && !cancelled) {
                action = '<span style="font-size:12px;color:#6b7280">Paid - contact admin to cancel</span>';
            }

            rows += '<tr>' +
                '<td><a href="/event.html?id=' + r.eventId + '">' + escapeHtml(r.eventTitle) + '</a></td>' +
                '<td>' + formatDate(r.eventDate) + '</td>' +
                '<td>' + escapeHtml(r.venue) + '</td>' +
                '<td>' + fee + '</td>' +
                '<td>' + status + '</td>' +
                '<td>' + attendance + '</td>' +
                '<td>' + action + '</td>' +
                '</tr>';
        });

        document.getElementById('tableArea').innerHTML =
            '<table><thead><tr><th>Event</th><th>Date</th><th>Venue</th><th>Fee</th>' +
            '<th>Status</th><th>Attendance</th><th>Action</th></tr></thead><tbody>' + rows + '</tbody></table>';
    } catch (error) {
        document.getElementById('tableArea').innerHTML =
            '<div class="alert alert-error">' + escapeHtml(error.message) + '</div>';
    }
}

async function cancelRegistration(id) {
    if (!confirm('Are you sure you want to cancel this registration?')) return;
    try {
        const result = await api('/api/registrations/' + id, { method: 'DELETE' });
        showToast(result.message, 'success');
        loadRegistrations();
    } catch (error) {
        showToast(error.message, 'error');
    }
}

init();
