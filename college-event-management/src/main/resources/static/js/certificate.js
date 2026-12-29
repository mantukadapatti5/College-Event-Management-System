/* certificate.js - on-screen certificate (same design as the PDF) */

// Printed under the Principal's signature. Change it here if your college name changes
// (the PDF uses college.name / college.location from application.properties).
const COLLEGE_LINE = 'ATME College of Engineering, Mysore';

async function init() {
    document.getElementById('certArea').innerHTML = loadingHtml('Preparing your certificate...');
    const user = await loadNavbar('my');
    if (!user) {
        window.location.href = '/login.html';
        return;
    }

    const id = new URLSearchParams(window.location.search).get('id');
    try {
        const c = await api('/api/registrations/' + encodeURIComponent(id) + '/certificate');

        const eventDate = new Date(c.eventDate + 'T00:00:00').toLocaleDateString('en-IN',
            { day: 'numeric', month: 'long', year: 'numeric' });

        document.getElementById('certArea').innerHTML =
            '<div class="cert-actions">' +
                '<a class="btn btn-green" href="/api/registrations/' + encodeURIComponent(id) + '/certificate/pdf">⬇ Download PDF</a>' +
                '<button class="btn" onclick="window.print()">🖨 Print</button>' +
                '<a class="btn btn-gray" href="/my-registrations.html">Back</a>' +
            '</div>' +
            '<div class="certificate">' +
                '<img class="cert-logo" src="/images/college-logo.png" alt="College logo">' +
                '<h1>CERTIFICATE OF PARTICIPATION</h1>' +
                '<div class="cert-rule"></div>' +
                '<div class="cert-small">This is to certify that</div>' +
                '<div class="student-name">' + escapeHtml(c.studentName) + '</div>' +
                '<div class="cert-info">USN: ' + escapeHtml(c.usn) +
                    ' &nbsp;|&nbsp; Department: ' + escapeHtml(c.department) +
                    (c.semester ? ' &nbsp;|&nbsp; Semester: ' + escapeHtml(c.semester) : '') + '</div>' +
                '<div class="cert-small">has successfully participated in</div>' +
                '<div class="cert-event">' + escapeHtml(c.eventTitle) + '</div>' +
                '<div class="cert-when">held on ' + escapeHtml(eventDate) + ' at ' + escapeHtml(c.venue) +
                    (c.organizer ? '<br>Organized by ' + escapeHtml(c.organizer) : '') + '</div>' +
                '<div class="cert-sign">' +
                    '<img src="/images/principal-signature.png" alt="Principal signature">' +
                    '<div class="line"></div><b>Principal</b><small>' + escapeHtml(COLLEGE_LINE) + '</small>' +
                '</div>' +
                '<div class="cert-foot"><span>Certificate No: ' + escapeHtml(c.certificateNo) + '</span>' +
                    '<span>Issued on: ' + escapeHtml(c.issuedOn) + '</span></div>' +
            '</div>';
    } catch (error) {
        document.getElementById('certArea').innerHTML =
            '<div class="alert alert-error">' + escapeHtml(error.message) +
            '</div><p><a href="/my-registrations.html">&larr; Back to My Registrations</a></p>';
    }
}

init();
