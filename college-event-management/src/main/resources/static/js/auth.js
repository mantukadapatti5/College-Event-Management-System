/* auth.js - login and sign-up forms */

async function initLogin() {
    await loadNavbar('login');

    const button = document.getElementById('loginBtn');

    async function doLogin() {
        const email = document.getElementById('email').value.trim();
        const password = document.getElementById('password').value;

        if (!email || !password) {
            showToast('Please enter your email and password', 'error');
            return;
        }

        setBusy(button, true, 'Logging in...');
        try {
            const user = await api('/api/auth/login', {
                method: 'POST',
                body: { email: email, password: password }
            });

            // If the user came from another page, send them back there
            const next = new URLSearchParams(window.location.search).get('next');
            if (next && next.startsWith('/') && !next.startsWith('//')) {
                window.location.href = next;
            } else if (user.role === 'ADMIN') {
                window.location.href = '/admin.html';
            } else {
                window.location.href = '/dashboard.html';
            }
        } catch (error) {
            showToast(error.message, 'error');
            setBusy(button, false);
        }
    }

    button.addEventListener('click', doLogin);
    document.getElementById('password').addEventListener('keydown', function (e) {
        if (e.key === 'Enter') doLogin();
    });
}

async function initRegister() {
    await loadNavbar('register');

    // department list comes from the database
    try {
        const departments = await api('/api/departments');
        document.getElementById('department').innerHTML = '<option value="">Select</option>' +
            departments.map(function (d) {
                return '<option value="' + d.id + '">' + escapeHtml(d.code) + ' - ' + escapeHtml(d.name) + '</option>';
            }).join('');
    } catch (error) {
        showToast(error.message, 'error');
    }

    const button = document.getElementById('registerBtn');
    const errorBox = document.getElementById('formError');

    // same rules as the server (the server checks them again)
    function validate(f) {
        if (!/^[A-Za-z][A-Za-z .'-]{1,99}$/.test(f.name)) return 'Enter your full name (letters only).';
        if (!/^[0-9][A-Za-z]{2}[0-9]{2}[A-Za-z]{2,3}[0-9]{3}$/.test(f.usn)) return 'Enter a valid USN, for example 4AD24CS001.';
        if (!f.departmentId) return 'Please select your department.';
        if (!f.semester) return 'Please select your semester.';
        if (f.phone && !/^[6-9][0-9]{9}$/.test(f.phone)) return 'Phone number must be 10 digits.';
        if (!/^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/.test(f.email)) return 'Enter a valid email address.';
        if (f.password.length < 8) return 'Password must be at least 8 characters.';
        if (!/[A-Za-z]/.test(f.password) || !/[0-9]/.test(f.password)) return 'Password needs at least one letter and one number.';
        if (f.password !== f.confirm) return 'Passwords do not match.';
        return null;
    }

    button.addEventListener('click', async function () {
        const form = {
            name: document.getElementById('name').value.trim(),
            usn: document.getElementById('usn').value.trim().toUpperCase(),
            departmentId: document.getElementById('department').value,
            semester: document.getElementById('semester').value,
            phone: document.getElementById('phone').value.trim(),
            email: document.getElementById('email').value.trim(),
            password: document.getElementById('password').value,
            confirm: document.getElementById('confirmPassword').value
        };

        const problem = validate(form);
        errorBox.textContent = problem || '';
        if (problem) return;

        setBusy(button, true, 'Creating account...');
        try {
            const result = await api('/api/auth/register', {
                method: 'POST',
                body: {
                    name: form.name,
                    usn: form.usn,
                    departmentId: Number(form.departmentId),
                    semester: Number(form.semester),
                    phone: form.phone || null,
                    email: form.email,
                    password: form.password
                }
            });
            showToast(result.message, 'success');
            setTimeout(function () { window.location.href = '/login.html'; }, 1500);
        } catch (error) {
            errorBox.textContent = error.message;
            showToast(error.message, 'error');
            setBusy(button, false);
        }
    });
}
