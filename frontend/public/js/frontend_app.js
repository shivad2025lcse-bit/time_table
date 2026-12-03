// =========================
// ROLE-BASED AUTHENTICATION
// =========================
const AUTH_CONFIG = {
    STUDENT: { prefix: 's', title: 'Student Login', example: '711122104033', icon: 'fa-user-graduate', color: 'success' },
    FACULTY: { prefix: 'f', title: 'Faculty Login', example: 'fkeerj012345', icon: 'fa-chalkboard-user', color: 'warning' },
    ADMIN: { prefix: 'a', title: 'Admin Login', example: 'shiva25012007', icon: 'fa-user-shield', color: 'danger' }
};
const ADMIN_USERNAME = 'shiva25012007';
const ADMIN_INITIAL_PASSWORD = 'password123';

function escapeHtml(value) {
    return String(value ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}
window.escapeHtml = escapeHtml;

function _getStudentDisplayName(s) {
    if (!s) return '-';
    const f = String(s.firstName || '').trim();
    const lRaw = String(s.lastName || '').trim();
    const l = lRaw && lRaw !== '.' ? lRaw : '';
    const combined = `${f}${l ? ' ' + l : ''}`.trim();
    return combined || String(s.name || s.studentName || '').trim() || '-';
}

function _getFacultyDisplayName(t) {
    if (!t) return '-';
    const f = String(t.firstName || '').trim();
    const lRaw = String(t.lastName || '').trim();
    const l = lRaw && lRaw !== '.' ? lRaw : '';
    const combined = `${f}${l ? ' ' + l : ''}`.trim();
    return combined || String(t.displayName || t.name || '').trim() || '-';
}

function normalizeNamePart(name) {
    return String(name || '').toLowerCase().replace(/[^a-z]/g, '');
}

function buildGeneratedUsername(role, fullName) {
    if (role === 'STUDENT') return ''; // Students now use Register Number
    const clean = normalizeNamePart(fullName);
    const words = String(fullName || '').trim().split(/\s+/).filter(Boolean);
    const first = normalizeNamePart(words[0] || '');
    const last = normalizeNamePart(words[words.length - 1] || '');
    if (!first || !last || first.length < 4) return '';
    return AUTH_CONFIG[role].prefix + first.slice(0, 4) + last.charAt(0) + '012345';
}

function buildClassAdvisorUsername(fullName) {
    const words = String(fullName || '').trim().split(/\s+/).filter(Boolean);
    const first = normalizeNamePart(words[0] || '');
    if (!first || first.length < 4) return '';
    return 'a' + first.slice(0, 4);
}

function getClassAdvisorPassword(username) {
    const clean = String(username || '').toLowerCase();
    const saved = localStorage.getItem('sece_password_' + clean);
    return saved ? saved : '12345';
}

function buildGeneratedPassword(role, username) {
    const clean = String(username || '').toLowerCase();
    if (role === 'ADMIN') return ADMIN_INITIAL_PASSWORD;
    if (role === 'ADMIN' || role === 'FACULTY') return ADMIN_INITIAL_PASSWORD;
    if (role === 'STUDENT') return ''; // Handled by getStudentPassword
    return clean.startsWith(AUTH_CONFIG[role].prefix) ? clean.slice(1) : clean;
}

function getStudentPassword(student) {
    const firstName = String(student.firstName || student.name || '').split(' ')[0].toUpperCase();
    const phoneStr = String(student.phone || '').replace(/\D/g, '');
    const last4 = phoneStr.length >= 4 ? phoneStr.slice(-4) : '0000';
    return firstName + last4;
}

function isLowercaseAlnum(value) {
    return /^[a-z0-9]+$/.test(value);
}

async function readAuthResponse(response) {
    const body = await response.text();
    let result = {};
    if (body) {
        try {
            result = JSON.parse(body);
        } catch {
            result = { message: body };
        }
    }
    if (!response.ok) {
        throw new Error(result.message || result.error || `Request failed with HTTP ${response.status}.`);
    }
    return result;
}

function getStoredPassword(username) {
    const clean = String(username || '').toLowerCase();
    if (clean === '25cs316') return 'shiv9293';

    const saved = localStorage.getItem('sece_password_' + clean);
    if (saved) return saved;
    if (clean === ADMIN_USERNAME) return ADMIN_INITIAL_PASSWORD;

    const student = studentsRoster.find(s => String(s.roll || '').toLowerCase() === clean);
    if (student) return getStudentPassword(student);

    if (clean.startsWith('f')) {
        const staff = staffDirectory.find(s => buildGeneratedUsername('FACULTY', s.name) === clean);
        return staff ? buildGeneratedPassword('FACULTY', clean) : null;
    }
    return null;
}

function isValidUsername(role, username) {
    const clean = String(username || '').trim().toLowerCase();
    if (role === 'ADMIN') return clean === ADMIN_USERNAME;
    if (role === 'STUDENT') {
        if (clean === '25cs316') return true;
        return studentsRoster.some(s => String(s.roll || '').toLowerCase() === clean);
    }
    if (role === 'FACULTY') {
        if (!isLowercaseAlnum(clean)) return false;
        return staffDirectory.some(s => buildGeneratedUsername('FACULTY', s.name) === clean);
    }
    if (role === 'CLASS_ADVISOR') {
        if (!isLowercaseAlnum(clean)) return false;
        return staffDirectory.some(s => buildClassAdvisorUsername(s.name) === clean);
    }
    return false;
}

function usernameRuleText(role) {
    if (role === 'ADMIN') return `Admin username is fixed: "${ADMIN_USERNAME}". Initial password: "${ADMIN_INITIAL_PASSWORD}".`;
    if (role === 'FACULTY') return `Enter your generated username provided by the Administrator.`;
    if (role === 'STUDENT') return `Student username is your Register Number. Initial password is UPPERCASE First Name + last 4 digits of Mobile Number.`;
    if (role === 'CLASS_ADVISOR') return 'Enter the Class Advisor username provided by the Administrator.';
    const config = AUTH_CONFIG[role];
    return `${role} username = "${config.prefix}" + first 4 letters of first name + last name initial + 012345. Example: ${config.example}.`;
}

function openLoginForm(role) {
    const config = AUTH_CONFIG[role];
    window._selectedLoginRole = role;
    const roleInput = document.getElementById('selectedLoginRole');
    if (roleInput) roleInput.value = role;
    document.getElementById('loginRoleBadge').innerText = role;
    document.getElementById('loginTitle').innerText = config.title;
    document.getElementById('loginHint').innerText = usernameRuleText(role);
    document.getElementById('usernameRule').innerText = role === 'FACULTY' ? 'Example: fkeerj012345 or smithp012345' : (role === 'STUDENT' ? 'Example: 25cs303 or studenta' : `Example: ${config.example}`);
    const pwHintEl = document.getElementById('loginPasswordHint');
    if (pwHintEl) {
        if (role === 'FACULTY') pwHintEl.innerHTML = 'Initial password for faculty accounts is <code>password123</code>.';
        else if (role === 'ADMIN') pwHintEl.innerHTML = 'Initial password for Admin (<code>shiva25012007</code>) is <code>password123</code>.';
        else pwHintEl.innerHTML = 'For enrolled students: UPPERCASE First Name + last 4 mobile digits (or <code>password123</code> for test accounts).';
    }
    document.getElementById('loginUsername').placeholder = role === 'FACULTY' ? 'e.g. fkeerj012345 or smithp012345' : config.example;
    document.getElementById('loginIcon').innerHTML =
        `<i class="fa-solid ${config.icon}"></i>`;

    const errBanner = document.getElementById('loginErrorBanner');
    if (errBanner) { errBanner.classList.add('d-none'); errBanner.textContent = ''; }
    const form = document.getElementById('roleLoginForm');
    if (form) form.reset();

    document.getElementById('roleSelection').classList.add('login-hidden');
    document.getElementById('loginFormPanel').classList.remove('login-hidden');
    document.getElementById('loginUsername').focus();
}

function backToRoleSelection() {
    window._selectedLoginRole = null;
    const errBanner = document.getElementById('loginErrorBanner');
    if (errBanner) { errBanner.classList.add('d-none'); errBanner.textContent = ''; }
    document.getElementById('loginFormPanel').classList.add('login-hidden');
    document.getElementById('roleSelection').classList.remove('login-hidden');
    document.getElementById('roleLoginForm').reset();
}

function setLoginErrorBanner(msg) {
    const errBanner = document.getElementById('loginErrorBanner');
    if (errBanner) {
        if (msg) {
            errBanner.textContent = msg;
            errBanner.classList.remove('d-none');
        } else {
            errBanner.textContent = '';
            errBanner.classList.add('d-none');
        }
    }
}

function showRepaintedLoginAlert(msg) {
    setLoginErrorBanner(msg);
    requestAnimationFrame(() => setTimeout(() => alert(msg), 25));
}

function toggleLoginPassword() {
    const input = document.getElementById('loginPassword');
    const icon = document.getElementById('loginPasswordEye');
    input.type = input.type === 'password' ? 'text' : 'password';
    icon.className = input.type === 'password' ? 'fa-solid fa-eye' : 'fa-solid fa-eye-slash';
}

async function handleRoleLogin(e) {
    e.preventDefault();
    const badgeRole = (document.getElementById('loginRoleBadge')?.innerText || '').trim().toUpperCase();
    const inputRole = (document.getElementById('selectedLoginRole')?.value || '').trim().toUpperCase();
    const role = (window._selectedLoginRole || (badgeRole && AUTH_CONFIG[badgeRole] ? badgeRole : inputRole) || 'STUDENT').toUpperCase();
    const usernameInputRaw = document.getElementById('loginUsername').value.trim();
    const username = usernameInputRaw.toLowerCase();
    const password = document.getElementById('loginPassword').value;
    const loginBtn = document.getElementById('roleLoginBtn');

    if (!usernameInputRaw || !password) {
        alert('Please enter your username and password.');
        showRepaintedLoginAlert('Please enter your username and password.');
        return;
    }

    setLoginErrorBanner('');
    // Show loading state
    if (loginBtn) { loginBtn.disabled = true; loginBtn.innerHTML = '<span class="spinner-border spinner-border-sm me-2"></span>Logging in...'; }

    // Step 1: Try backend API authentication first (preserve exact case so both 25cs315 and 25CS315 work)
    let backendResponded = false;
    try {
        const res = await fetch('/api/auth/login', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ username: usernameInputRaw, password })
        });
        backendResponded = true;

        if (res.ok) {
            const data = await res.json();
            const actualRole = (data.role || '').replace('ROLE_', '');
            if (actualRole && actualRole !== role) {
                if (loginBtn) { loginBtn.disabled = false; loginBtn.innerHTML = '<i class="fa-solid fa-right-to-bracket me-1"></i> Login'; }
                alert(`This account has ${actualRole} access. Please use the ${actualRole} login card.`);
                return;
            }
            // Backend login success - store token and user info
            localStorage.setItem('jwt_token', data.token);
            localStorage.setItem('user_info', JSON.stringify(data));
            localStorage.setItem('sece_logged_in_user', (data.username || username).toLowerCase());
            localStorage.setItem('sece_logged_in_role', role);
            currentUserRole = role;

            // Fetch student's section from backend before redirecting
            if (role === 'STUDENT') {
                try {
                    const stuRes = await fetch('/api/students', { headers: { 'Authorization': 'Bearer ' + data.token } });
                    if (stuRes.ok) {
                        const students = await stuRes.json();
                        const me = students.find(s =>
                            (s.user && String(s.user.username || '').toLowerCase() === username) ||
                            String(s.registerNumber || '').toLowerCase() === username
                        );
                        if (me && me.section) {
                            const secName = me.section.sectionName || me.section.name || '';
                            if (secName) {
                                currentSection = secName;
                                localStorage.setItem('sece_last_viewed_section', secName);
                            }
                        }
                    }
                } catch (err) { console.warn('Could not fetch student section', err); }
                window.location.href = '/student';
            } else if (role === 'ADMIN') {
                window.location.href = '/admin';
            } else {
                window.location.href = '/faculty';
            }
            return;
        }
        // Handle server/proxy errors distinctly from invalid credentials
        if (loginBtn) { loginBtn.disabled = false; loginBtn.innerHTML = '<i class="fa-solid fa-right-to-bracket me-1"></i> Login'; }
        if (res.status >= 500) {
            setTimeout(() => alert('Backend server is starting up or temporarily unavailable (HTTP ' + res.status + '). Please wait a few seconds and try again.'), 0);
            showRepaintedLoginAlert('Backend server is starting up or temporarily unavailable (HTTP ' + res.status + '). Please wait a few seconds and try again.');
        } else {
            let errText = 'Invalid username or password.';
            try {
                const errJson = await res.json();
                if (errJson && errJson.message) errText = errJson.message;
                else if (errJson && errJson.error) errText = errJson.error;
            } catch (_) { }
            setTimeout(() => alert(errText), 0);
            const roleHint = role === 'FACULTY'
                ? ' Check Caps Lock or click the eye icon to clear browser autofill (initial faculty password is password123).'
                : (role === 'STUDENT'
                    ? ' Check Caps Lock or click the eye icon (enrolled student default is UPPERCASE First Name + last 4 mobile digits; test accounts use password123).'
                    : '');
            setLoginErrorBanner(errText + roleHint);
            requestAnimationFrame(() => setTimeout(() => alert(errText), 25));
        }
        return;
    } catch (networkErr) {
        console.warn('Backend unreachable, falling back to local auth', networkErr);
    }

    if (backendResponded) return;

    // Step 2: Fallback to local validation (for hardcoded admin / offline mode)
    if (loginBtn) { loginBtn.disabled = false; loginBtn.innerHTML = '<i class="fa-solid fa-right-to-bracket me-2"></i>Login'; }

    if (!isLowercaseAlnum(username) || !/^[a-zA-Z0-9]+$/.test(password)) {
        alert('Username must be lowercase letters and numbers. Password can contain both uppercase and lowercase letters and numbers.');
        return;
    }
    if (!isValidUsername(role, username)) {
        alert(`Invalid ${role.toLowerCase()} username.\n${usernameRuleText(role)}`);
        return;
    }
    const expectedPassword = getStoredPassword(username);
    if (!expectedPassword || password !== expectedPassword) {
        alert('Invalid username or password.');
        return;
    }

    currentUserRole = role;
    localStorage.setItem('sece_logged_in_user', username);
    localStorage.setItem('sece_logged_in_role', role);

    if (role === 'STUDENT') {
        const stu = typeof studentsRoster !== 'undefined' ? studentsRoster.find(s => (s.username || String(s.roll || '').toLowerCase()) === username) : null;
        if (stu) {
            const sec = stu.sec || (stu.section ? (stu.section.sectionName || stu.section.name || stu.section) : null);
            if (sec) { currentSection = sec; localStorage.setItem('sece_last_viewed_section', currentSection); }
        }
    }

    if (role === 'ADMIN') { window.location.href = '/admin'; }
    else if (role === 'FACULTY') { window.location.href = '/faculty'; }
    else { window.location.href = '/student'; }
}

function logoutUser() {
    localStorage.removeItem('sece_logged_in_user');
    localStorage.removeItem('sece_logged_in_role');
    localStorage.removeItem('jwt_token');
    localStorage.removeItem('user_info');
    localStorage.removeItem('sece_last_viewed_section');
    localStorage.removeItem('sece_last_viewed_dept');
    currentSection = '';
    currentDept = '';
    window.currentSection = '';
    window.currentTimetableEntries = [];
    window.currentTimetableEntriesLoaded = false;
    currentUserRole = null;
    window.location.href = '/login';
}

// =========================
// ACCOUNT SETTINGS: change username / password after login
// =========================
function openAccountSettingsModal() {
    const username = localStorage.getItem('sece_logged_in_user') || '';
    const role = currentUserRole;
    document.getElementById('asCurrentUsername').innerText = username || '-';
    document.getElementById('asUsernameHint').innerText =
        role === 'ADMIN' ? 'Admin username is fixed and cannot be changed.' :
            'Username is fixed from the enrolled/staff name. Only the password can be changed.';
    const u = document.getElementById('asNewUsername');
    if (u) { u.value = ''; u.disabled = true; u.placeholder = 'Username cannot be changed'; }
    document.getElementById('accountSettingsForm').reset();
    new bootstrap.Modal(document.getElementById('accountSettingsModal')).show();
}

function handleAccountSettingsSubmit(e) {
    e.preventDefault();
    const username = localStorage.getItem('sece_logged_in_user');
    const role = currentUserRole;
    if (!username || !role) { alert('Please log in first.'); return; }

    const newPassword = document.getElementById('asNewPassword').value;
    const confirmPassword = document.getElementById('asConfirmPassword').value;
    if (!newPassword || !confirmPassword) { alert('Enter and confirm your new password.'); return; }
    if (!isLowercaseAlnum(newPassword) || !isLowercaseAlnum(confirmPassword)) {
        alert('Password can contain only lowercase letters and numbers.');
        return;
    }
    if (newPassword.length < 4) { alert('Password must be at least 4 characters.'); return; }
    if (newPassword !== confirmPassword) { alert('New passwords do not match.'); return; }

    localStorage.setItem('sece_password_' + username, newPassword);
    const modalEl = document.getElementById('accountSettingsModal');
    const modal = bootstrap.Modal.getInstance(modalEl);
    if (modal) modal.hide();
    document.getElementById('accountSettingsForm').reset();
    showToast('Password Updated', 'Your new password has been saved successfully.');
}

function updateForgotPasswordHint() {
    const role = document.getElementById('fpUserType')?.value || 'STUDENT';
    const config = AUTH_CONFIG[role] || AUTH_CONFIG.FACULTY;
    const identifier = document.getElementById('fpIdentifier');
    const usernameHint = document.getElementById('fpUsernameHint');
    const isAdmin = role === 'ADMIN';
    const mobileGroup = document.getElementById('fpMobileGroup');
    const adminEmailGroup = document.getElementById('fpAdminEmailGroup');
    const mobileInput = document.getElementById('fpMobile');
    const emailInput = document.getElementById('fpAdminEmail');
    const verifyButton = document.getElementById('fpVerifyButton');
    const mobileHint = document.getElementById('fpMobileHint');

    if (identifier && config) identifier.placeholder = config.example;
    if (usernameHint) usernameHint.innerText = usernameRuleText(role);
    if (mobileGroup) mobileGroup.classList.toggle('d-none', isAdmin);
    if (adminEmailGroup) adminEmailGroup.classList.toggle('d-none', !isAdmin);
    if (mobileInput) mobileInput.required = !isAdmin;
    if (emailInput) emailInput.required = isAdmin;
    if (verifyButton) verifyButton.textContent = isAdmin ? 'Verify administrator email' : 'Verify mobile number';
    if (mobileHint) mobileHint.textContent = 'Enter the mobile number registered to this account. The number is checked by the server.';
    invalidateRecoveryVerification();
}

function invalidateRecoveryVerification() {
    const form = document.getElementById('forgotPasswordForm');
    if (!form) return;
    form.dataset.recoveryVerified = 'false';
    ['fpNewPassword', 'fpConfirmPassword'].forEach(id => {
        const input = document.getElementById(id);
        if (input) {
            input.disabled = true;
            input.value = '';
            input.type = 'password';
        }
    });
    document.querySelectorAll('#forgotPasswordForm button[aria-pressed]').forEach(button => {
        button.setAttribute('aria-pressed', 'false');
        button.setAttribute('aria-label', button.getAttribute('aria-label').replace(/^Hide/, 'Show'));
        const icon = button.querySelector('i');
        if (icon) icon.className = 'fa-solid fa-eye';
    });
    const submit = document.getElementById('fpSubmitButton');
    if (submit) submit.disabled = true;
    const status = document.getElementById('fpRecoveryStatus');
    if (status) {
        status.textContent = '';
        status.className = 'small mb-3';
    }
}

function openForgotPasswordForLogin() {
    const badgeRole = (document.getElementById('loginRoleBadge')?.innerText || '').trim().toUpperCase();
    const role = window._selectedLoginRole || (badgeRole && AUTH_CONFIG[badgeRole] ? badgeRole : document.getElementById('selectedLoginRole')?.value) || 'STUDENT';
    document.getElementById('fpUserType').value = role;
    updateForgotPasswordHint();
    const modal = new bootstrap.Modal(document.getElementById('forgotPasswordModal'));
    modal.show();
}

function restoreLoginSession() {
    const username = localStorage.getItem('sece_logged_in_user');
    const role = localStorage.getItem('sece_logged_in_role');
    const hasBackendToken = !!localStorage.getItem('jwt_token');

    if (hasBackendToken) {
        // We are using backend auth
        try {
            const userInfo = JSON.parse(localStorage.getItem('user_info') || '{}');
            if (userInfo && userInfo.role) {
                const shortRole = userInfo.role.replace('ROLE_', '');
                currentUserRole = shortRole;
                // For backend students, store their username so currentStudentRecord() can find them
                if (shortRole === 'STUDENT' && userInfo.username) {
                    localStorage.setItem('sece_logged_in_user', userInfo.username);
                    // Load student's section from backend
                    apiFetch('/api/students').then(res => {
                        if (res && res.ok) {
                            res.json().then(students => {
                                const me = students.find(s => s.user && s.user.username === userInfo.username);
                                if (me) {
                                    const secObj = me.section || me.sec;
                                    let secName = typeof secObj === 'string' ? secObj : (secObj ? (secObj.sectionName || secObj.name || '') : '');
                                    if (secName) {
                                        currentSection = secName;
                                        localStorage.setItem('sece_last_viewed_section', secName);
                                    }
                                    // Add to studentsRoster if not present
                                    const alreadyInRoster = studentsRoster.find(s => s.username === userInfo.username);
                                    if (!alreadyInRoster) {
                                        studentsRoster.push({
                                            id: me.id,
                                            roll: me.registerNumber || me.roll || userInfo.username,
                                            firstName: me.firstName || '',
                                            name: me.name || (me.firstName + ' ' + (me.lastName || '')).trim(),
                                            email: me.email || '-',
                                            collegeEmail: me.collegeEmail || '-',
                                            phone: me.phone || '0000000000',
                                            username: userInfo.username,
                                            sec: secName || 'II CSE A',
                                            section: secObj
                                        });
                                    }
                                }
                                switchRole(shortRole, true);
                            });
                        } else {
                            switchRole(shortRole, true);
                        }
                    }).catch(() => switchRole(shortRole, true));
                } else {
                    switchRole(shortRole, true);
                }
            }
        } catch (e) {
            console.error('Error restoring backend session roles in UI', e);
        }
        return;
    }

    if (username && role && isValidUsername(role, username) && getStoredPassword(username)) {
        currentUserRole = role;

        if (role === 'STUDENT') {
            const stu = typeof studentsRoster !== 'undefined' ? studentsRoster.find(s => (s.username || String(s.roll || '').toLowerCase()) === username) : null;
            if (stu) {
                const sec = stu.sec || (stu.section ? (stu.section.sectionName || stu.section.name || stu.section) : null);
                if (sec) {
                    currentSection = sec;
                    localStorage.setItem('sece_last_viewed_section', currentSection);
                }
            }
        }

        const currentRoleLabel = document.getElementById('currentRoleLabel');
        if (currentRoleLabel) currentRoleLabel.innerText = `Role: ${role}`;
        const usernameLabel = document.getElementById('loggedInUsernameLabel');
        if (usernameLabel) usernameLabel.innerText = `Username: ${username}`;

        // Don't redirect if we are already on a dashboard page
        if (window.location.pathname === '/login' || window.location.pathname === '/' || window.location.pathname === '/login.html') {
            if (role === 'ADMIN') window.location.href = '/admin';
            else if (role === 'FACULTY') window.location.href = '/faculty';
            else window.location.href = '/student';
        } else {
            switchRole(role, true);
        }
    } else {
        // If not logged in and not on login page, redirect to login
        if (window.location.pathname !== '/login' && window.location.pathname !== '/' && window.location.pathname !== '/login.html') {
            window.location.href = '/login';
        }
    }
}


// =========================
// Storage Keys
// =========================
const STUDENT_STORAGE_KEY = 'sece_students_roster_v1';
const TIMETABLE_STORAGE_KEY = 'sece_timetable_edits_v1';
const SECTIONS_STORAGE_KEY = 'sece_sections_v2';
const RESOURCES_STORAGE_KEY = 'sece_admin_resources_v1';
const STAFF_STORAGE_KEY = 'sece_staff_directory_v1';
const SUBSTITUTION_STORAGE_KEY = 'sece_substitutions_v1';
const COVERAGE_REQUESTS_KEY = 'sece_coverage_requests_v1';
const LEAVE_STATE_KEY_PREFIX = 'sece_on_leave_';
const FACULTY_LEAVES_KEY = 'sece_faculty_leaves_v1';

// =========================
// PERSISTENT STUDENT ROSTER
// =========================

function loadSavedStudents() {
    try {
        const saved = localStorage.getItem(STUDENT_STORAGE_KEY);
        if (!saved) return [];
        const parsed = JSON.parse(saved);
        return Array.isArray(parsed) ? parsed : [];
    } catch (error) {
        console.error('Unable to load saved students:', error);
        return [];
    }
}

function saveStudents() {
    localStorage.setItem(STUDENT_STORAGE_KEY, JSON.stringify(studentsRoster));
}

function canManageStudents() {
    const effectiveRole = getEffectiveRole();
    if (!currentUserRole && (effectiveRole === 'ADMIN' || effectiveRole === 'FACULTY')) {
        currentUserRole = effectiveRole;
    }
    return effectiveRole === 'ADMIN' || effectiveRole === 'FACULTY';
}
function ensureStudentManagementAccess() {
    if (!canManageStudents()) {
        alert('Access denied. Only Faculty and Admin can add or remove students.');
        return false;
    }
    return true;
}

function canManageSections() {
    const effectiveRole = getEffectiveRole();
    if (!currentUserRole && effectiveRole === 'ADMIN') {
        currentUserRole = effectiveRole;
    }
    return effectiveRole === 'ADMIN';
}
function ensureSectionManagementAccess() {
    if (!canManageSections()) {
        alert('Access denied. Only Admin can add or remove sections.');
        return false;
    }
    return true;
}

function clearSavedStudents() {
    if (currentUserRole !== 'ADMIN') {
        alert('Only Admin can clear the saved student roster.');
        return;
    }
    if (!confirm('Delete all saved student records from this browser?')) return;
    studentsRoster = [];
    saveStudents();
    localStorage.setItem('sece_students_roster_v1', JSON.stringify(studentsRoster));
    renderStudentsRoster();
    showToast('Student Records Cleared', 'All locally saved student records were removed.');
}


// System State
let currentUserRole = null; // Set only after successful login
let currentDept = localStorage.getItem('sece_last_viewed_dept') || '';
let currentSection = localStorage.getItem('sece_last_viewed_section') || '';

// Official Data Extracted from Uploaded Schedule Image (II CSE C)
const DEFAULT_TIMETABLE_DATA = {};

// =========================
// PERSISTENT TIMETABLE EDITS
// =========================

function loadSavedTimetable() {
    const merged = JSON.parse(JSON.stringify(DEFAULT_TIMETABLE_DATA));

    // 1. Inject custom built timetables (for activeSections and currentSection)
    const builtSectionNames = new Set(activeSections.map(s => s.name));
    if (typeof currentSection !== 'undefined' && currentSection) builtSectionNames.add(currentSection);
    builtSectionNames.forEach(secName => {
        const builtSaved = localStorage.getItem(`sece_tt_built_${secName}`);
        if (builtSaved) {
            try {
                const built = JSON.parse(builtSaved);
                if (built && built.grid) {
                    merged[secName] = {};
                    Object.keys(built.grid).forEach(day => {
                        merged[secName][day] = [];
                        for (let i = 1; i <= 8; i++) {
                            const k = i === 8 ? 'ACT' : `P${i}`;
                            const pData = built.grid[day][k] || '';
                            const parts = pData.split(',').map(s => s.trim());
                            const subTxt = parts[0] || 'FREE';
                            const lowSub = subTxt.toLowerCase();
                            let cat = 'cat-theory';
                            if (lowSub.includes('lab') || lowSub.includes('practical') || lowSub.includes('project')) cat = 'cat-lab';
                            else if (lowSub === 'alt') cat = 'cat-alt';
                            merged[secName][day].push({
                                sub: subTxt,
                                faculty: parts[1] || '',
                                venue: parts[2] || '',
                                cat: cat
                            });
                        }
                    });
                }
            } catch (e) { console.error('Error parsing built timetable:', e); }
        }
    });

    // 2. Layer on top period-level edits
    try {
        const saved = localStorage.getItem(TIMETABLE_STORAGE_KEY);
        if (!saved) return merged;
        const edits = JSON.parse(saved);
        Object.keys(edits).forEach(section => {
            if (!merged[section]) merged[section] = {};
            Object.keys(edits[section]).forEach(day => {
                if (!merged[section][day]) merged[section][day] = [];
                Object.keys(edits[section][day]).forEach(pIdx => {
                    merged[section][day][pIdx] = edits[section][day][pIdx];
                });
            });
        });
        return merged;
    } catch (error) {
        console.error('Unable to load saved timetable edits:', error);
        return merged;
    }
}

// Save only the single slot that changed, keyed by section/day/period,
// so each edit is stored independently and never overwrites unrelated slots.
function saveTimetableEdit(section, day, pIdx, slotData) {
    let edits = {};
    try {
        const saved = localStorage.getItem(TIMETABLE_STORAGE_KEY);
        if (saved) edits = JSON.parse(saved);
    } catch (error) {
        console.error('Unable to read existing timetable edits:', error);
    }
    if (!edits[section]) edits[section] = {};
    if (!edits[section][day]) edits[section][day] = {};
    edits[section][day][pIdx] = slotData;
    localStorage.setItem(TIMETABLE_STORAGE_KEY, JSON.stringify(edits));

    // API Integration: Persist override to MySQL backend
    fetch('/api/operations/overrides', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
            section: section,
            day: day,
            periodIndex: pIdx,
            subject: slotData.subject || '',
            faculty: slotData.faculty || '',
            venue: slotData.venue || '',
            category: slotData.cat || ''
        })
    }).catch(err => console.error("API Sync failed", err));
}

// Course Incharge Reference List
const courseReferenceList = [
    { short: 'IoT', code: 'P23CS408 Internet of Things', faculty: 'Mr.V.Parthipan, AP/ECE', venue: '1CloudHub', cat: 'PC', credits: 3, hrs: '4' },
    { short: 'DVT', code: 'P23CS513 Data Visualization Techniques', faculty: 'Dr.A.Anandaraj, AP/CSE', venue: '1CloudHub', cat: 'PE', credits: 3, hrs: '4' },
    { short: 'BDA', code: 'P23CS521 Big Data Analytics', faculty: 'Dr.A.Sarfaraz Ahmed,AP/CSE', venue: '1CloudHub', cat: 'PE', credits: 3, hrs: '4' },
    { short: 'TQM', code: 'P23CS507 Total Quality Management', faculty: 'Dr.R.K.Suresh, Prof/MECH', venue: '1CloudHub', cat: 'OE', credits: 3, hrs: '3' },
    { short: 'PW', code: 'P23CS602 Project Work -œ Phase I', faculty: 'Dr.S.Ananthi, AP/CSE', venue: '1CloudHub', cat: 'PW', credits: 6, hrs: '14+7*' },
    { short: 'LIB', code: 'Library Hour', faculty: '-', venue: 'Library', cat: '-', credits: '-', hrs: '1*' },
    { short: 'TWM', code: 'Tutor Ward Meeting', faculty: 'Dr.S.Ananthi, AP/CSE', venue: '1CloudHub', cat: '-', credits: '-', hrs: '1' }
];

// Sample Students Roster Data
let studentsRoster = loadSavedStudents();

const DEFAULT_SECTIONS = [
    { dept: 'CSE', name: 'II CSE C', classroom: 'SF 04', capacity: 61 },
    { dept: 'CSE', name: 'II CSE A', classroom: 'SF 02', capacity: 60 },
    { dept: 'CSE', name: 'II CSE B', classroom: 'SF 03', capacity: 60 },
    { dept: 'IT', name: 'II IT A', classroom: 'IT 101', capacity: 60 },
    { dept: 'AIDS', name: 'II AI&DS A', classroom: 'AI 201', capacity: 60 }
];

function loadSections() {
    try {
        const saved = JSON.parse(localStorage.getItem(SECTIONS_STORAGE_KEY));
        return Array.isArray(saved) ? saved : JSON.parse(JSON.stringify(DEFAULT_SECTIONS));
    } catch (_) { return JSON.parse(JSON.stringify(DEFAULT_SECTIONS)); }
}
function saveSections() {
    localStorage.setItem(SECTIONS_STORAGE_KEY, JSON.stringify(activeSections));
    if (typeof window.invalidateTtSuggestionCatalog === 'function') window.invalidateTtSuggestionCatalog(true);
}
let activeSections = loadSections();

// Active timetable data = default schedule + any saved edits from Admin/Faculty
let timetableData = loadSavedTimetable();

// Remove legacy Admin credentials from the old version.
localStorage.removeItem('sece_password_shiv');
localStorage.removeItem('sece_recovery_mobile_shiv');
localStorage.removeItem('sece_password_aashwk01');

// Clear the old default student roster (Arun Kumar was removed; roster now starts empty).
// This runs once and is idempotent.
if (!localStorage.getItem('sece_roster_cleared_v2')) {
    localStorage.removeItem('sece_students_roster_v1');
    localStorage.setItem('sece_roster_cleared_v2', '1');
}

// Initial Load
setTimeout(() => {
    renderTimetableGrid();
    renderCourseRefTable();
    renderStudentsRoster();
    renderSectionsList();
    mergeCustomSubjectsIntoCourseList();
    populateEditSubjectSelect();
    populateEditVenueSelect();
    renderAdminResourcesUI();
    updateForgotPasswordHint();
    restoreLoginSession();
    // Populate faculty personal TT panel on load
    if (typeof window.renderFacultyPersonalTT === 'function') window.renderFacultyPersonalTT();

    renderNotificationStatus();
    toggleSubstitutionUI();
    const facultyDetailsModalEl = document.getElementById('facultyDetailsModal');
    if (facultyDetailsModalEl) facultyDetailsModalEl.addEventListener('show.bs.modal', () => { if (window.renderFacultyDetailsView) window.renderFacultyDetailsView(); });

    const substModalEl = document.getElementById('substitutionModal');
    if (substModalEl) {
        substModalEl.addEventListener('show.bs.modal', initSubstitutionModal);
    }

    const defaultsModalEl = document.getElementById('timetableDefaultsModal');
    if (defaultsModalEl) {
        defaultsModalEl.addEventListener('show.bs.modal', () => {
            const batchStart = localStorage.getItem('sece_global_custom_batch');
            const semText = localStorage.getItem('sece_global_custom_sem');
            const ay = localStorage.getItem('sece_global_custom_ay');

            if (batchStart) {
                const yearMatch = batchStart.match(/^(\d{4})/);
                if (yearMatch) {
                    const el = document.getElementById('modalBatchInputStandalone') || document.getElementById('modalBatchInput');
                    if (el) el.value = yearMatch[1];
                }
            }
            if (semText) {
                const el = document.getElementById('modalSemSelectStandalone') || document.getElementById('modalSemSelect');
                if (el) el.value = semText;
            }
            if (ay) {
                const el = document.getElementById('modalAcademicYearStandalone') || document.getElementById('modalAcademicYear');
                if (el) el.value = ay;
            }
        });
    }
});

// =========================
// STAFF AVAILABILITY & PERIOD SUBSTITUTION
// =========================

const DEFAULT_STAFF_DIRECTORY = [
    { name: 'Dr.S.K.Harikarthick', dept: 'CSE', status: 'Available' },
    { name: 'Mr.M.Karthickraja', dept: 'CSE', status: 'Available' },
    { name: 'Dr.N.Saranya', dept: 'CSE', status: 'Available' },
    { name: 'Mr.R.Karthick', dept: 'CSE', status: 'Available' },
    { name: 'Ms.E.Saranya', dept: 'CSE', status: 'Available' },
    { name: 'Dr.N.Murugavelli', dept: 'CSE', status: 'Available' },
    { name: 'Dr.M.P.Sindhu', dept: 'CSE', status: 'Available' },
    { name: 'Mr.B.Saravanan', dept: 'CSE', status: 'Available' },
    { name: 'Mr.P.Arunprakash', dept: 'IT', status: 'Available' },
    { name: 'Ms.R.Rajeswari', dept: 'AI&DS', status: 'Available' },
    { name: 'Keerthika J', displayName: 'Ms.J.Keerthika', dept: 'CSE', status: 'Available', classAdvisorFor: 'II CSE C' }
];

// Returns the localStorage key tracking whether a given staff member is on leave today
function leaveStateKey(staffName) {
    return LEAVE_STATE_KEY_PREFIX + staffName.replace(/\s+/g, '_') + '_' + todayDateStr();
}

// Returns true if the given staff name is recorded as on leave on a specific YYYY-MM-DD date
function isStaffOnLeaveOnDate(staffName, dateStr) {
    if (!staffName || !dateStr) return false;
    const staff = staffDirectory.find(item => isMatchingFaculty(item.name, { name: staffName, displayName: staffName }));
    const hasSharedLeave = facultyLeaves.some(leave =>
        String(leave.date || '') === String(dateStr) &&
        (isMatchingFaculty(leave.staffName, { name: staffName, displayName: staffName }) ||
            (staff?.id && String(leave.teacherId) === String(staff.id)))
    );
    if (hasSharedLeave) return true;
    return dateStr === todayDateStr() && localStorage.getItem(leaveStateKey(staffName)) === 'true';
}

// Returns true if the given staff name is recorded as on leave today
function isStaffOnLeaveToday(staffName) {
    return isStaffOnLeaveOnDate(staffName, todayDateStr());
}

// Staff availability directory + today's period substitutions + leave/coverage requests
// (initialized here, after their storage-key constants above, to avoid a
// temporal-dead-zone crash on page load)
let staffDirectory = loadStaffDirectory();
// Keep the known Class Advisor available even when an older localStorage staff list exists.
if (!staffDirectory.some(s => String(s.displayName || s.name).toLowerCase() === 'ms.j.keerthika' || buildGeneratedUsername('FACULTY', s.name) === 'fkeerj012345')) {
    staffDirectory.push({ name: 'Keerthika J', displayName: 'Ms.J.Keerthika', dept: 'CSE', status: 'Available', classAdvisorFor: 'II CSE C', personalEmail: '', collegeEmail: '' });
    saveStaffDirectory();
}
const CLASS_ADVISOR_ASSIGNMENTS = { 'adkeerj012345': 'II CSE C' };
let substitutions = loadSubstitutions();
let coverageRequests = loadCoverageRequests();
let facultyLeaves = loadFacultyLeaves();
let leavePlannerSectionEntries = {};

function loadStaffDirectory() {
    try {
        const saved = localStorage.getItem(STAFF_STORAGE_KEY);
        const data = saved ? JSON.parse(saved) : JSON.parse(JSON.stringify(DEFAULT_STAFF_DIRECTORY));
        return data.map(staff => ({ ...staff, collegeEmail: staff.collegeEmail || '' }));
    } catch (error) {
        console.error('Unable to load staff directory:', error);
        return JSON.parse(JSON.stringify(DEFAULT_STAFF_DIRECTORY)).map(staff => ({ ...staff, collegeEmail: '' }));
    }
}

function saveStaffDirectory() {
    localStorage.setItem(STAFF_STORAGE_KEY, JSON.stringify(staffDirectory));
    if (typeof window.invalidateTtSuggestionCatalog === 'function') window.invalidateTtSuggestionCatalog(true);
}

function loadSubstitutions() {
    try {
        const saved = localStorage.getItem(SUBSTITUTION_STORAGE_KEY);
        return saved ? JSON.parse(saved) : {};
    } catch (error) {
        console.error('Unable to load substitutions:', error);
        return {};
    }
}

function saveSubstitutions() {
    localStorage.setItem(SUBSTITUTION_STORAGE_KEY, JSON.stringify(substitutions));
}

function loadFacultyLeaves() {
    try {
        const saved = localStorage.getItem(FACULTY_LEAVES_KEY);
        return saved ? JSON.parse(saved) : [];
    } catch (error) {
        console.error('Unable to load faculty leave records:', error);
        return [];
    }
}

function saveFacultyLeaves() {
    localStorage.setItem(FACULTY_LEAVES_KEY, JSON.stringify(facultyLeaves));
}

async function operationsApiRequest(path, options = {}) {
    const fetchFn = typeof apiFetch === 'function' ? apiFetch : fetch;
    const response = await fetchFn(path, options);
    if (!response.ok) {
        const message = await response.text();
        throw new Error(message || `Request failed (${response.status})`);
    }
    if (response.status === 204) return null;
    const body = await response.text();
    return body.trim() ? JSON.parse(body) : null;
}

async function syncStaffDirectoryFromBackend() {
    const teachers = await operationsApiRequest('/api/teachers');
    if (!Array.isArray(teachers)) throw new Error('Faculty directory response was invalid.');

    const previous = staffDirectory;
    staffDirectory = teachers.map(teacher => {
        const name = `${teacher.firstName || ''} ${teacher.lastName || ''}`.trim();
        const displayName = teacher.displayName || name;
        const old = previous.find(staff =>
            (teacher.employeeId && staff.employeeId === teacher.employeeId) ||
            isMatchingFaculty(staff.name, { name, displayName })
        );
        return {
            id: teacher.id,
            employeeId: teacher.employeeId || '',
            userUsername: teacher.user?.username || '',
            name,
            displayName,
            designation: teacher.designation || '',
            subjectHandling: teacher.subjectHandling || '',
            dept: teacher.department?.code || teacher.department?.name || '',
            status: 'Available',
            collegeEmail: teacher.collegeEmail || old?.collegeEmail || '',
            classAdvisorFor: teacher.classAdvisorFor || old?.classAdvisorFor || ''
        };
    }).filter(staff => staff.name);
    saveStaffDirectory();
}

async function syncFacultyProfileFromBackend() {
    const teacher = await operationsApiRequest('/api/teachers/me');
    if (!teacher || !teacher.id) throw new Error('Your faculty profile is not linked to this account.');
    const name = `${teacher.firstName || ''} ${teacher.lastName || ''}`.trim();
    const userInfo = JSON.parse(localStorage.getItem('user_info') || '{}');
    const profile = {
        id: teacher.id,
        employeeId: teacher.employeeId || '',
        userUsername: String(userInfo.username || localStorage.getItem('sece_logged_in_user') || '').toLowerCase(),
        name,
        displayName: teacher.displayName || name,
        designation: teacher.designation || '',
        subjectHandling: teacher.subjectHandling || '',
        dept: teacher.department?.code || teacher.department?.name || '',
        status: 'Available',
        collegeEmail: teacher.collegeEmail || '',
        classAdvisorFor: teacher.classAdvisorFor || ''
    };
    window.currentFacultyProfile = profile;
    const index = staffDirectory.findIndex(item => String(item.id) === String(profile.id));
    if (index >= 0) staffDirectory[index] = { ...staffDirectory[index], ...profile };
    else staffDirectory.push(profile);
    saveStaffDirectory();
    return profile;
}

async function syncCoverageRequestsFromBackend() {
    const rows = await operationsApiRequest('/api/operations/coverage');
    if (!Array.isArray(rows)) throw new Error('Coverage request response was invalid.');
    coverageRequests = {};
    rows.forEach(row => {
        const pIdx = Number(row.periodIndex);
        if (!row.date || !row.sectionName || !row.day || !Number.isInteger(pIdx)) return;
        const key = substitutionKey(row.date, row.sectionName, row.day, pIdx);
        coverageRequests[key] = {
            id: row.id,
            date: row.date,
            section: row.sectionName,
            day: row.day,
            pIdx,
            subject: row.subjectName || '',
            venue: row.venueName || '',
            absentStaff: row.absentStaff || '',
            reason: row.reason || '',
            status: row.status || 'OPEN',
            requestedBy: row.requestedBy || null,
            requestedAt: row.requestedAt || null,
            createdAt: row.createdAt || null
        };
    });
    saveCoverageRequests();
}

async function syncSubstitutionsFromBackend() {
    const rows = await operationsApiRequest('/api/operations/substitutions');
    if (!Array.isArray(rows)) throw new Error('Substitution response was invalid.');
    substitutions = {};
    rows.forEach(row => {
        const pIdx = Number(row.periodIndex);
        if (!row.date || !row.sectionName || !row.day || !Number.isInteger(pIdx)) return;
        const key = substitutionKey(row.date, row.sectionName, row.day, pIdx);
        substitutions[key] = {
            id: row.id,
            date: row.date,
            section: row.sectionName,
            day: row.day,
            pIdx,
            originalFaculty: row.originalFaculty || '',
            substituteFaculty: row.substituteFaculty || '',
            reason: row.reason || '',
            assignedBy: row.assignedBy || '',
            assignedAt: row.assignedAt || ''
        };
    });
    saveSubstitutions();
    window.refreshCoverageHistoryIfOpen?.();
}

async function syncFacultyAssignedPeriodsFromBackend(faculty = resolveLoggedInFacultyRecord()) {
    if (!faculty?.id) {
        throw new Error('Your faculty profile is not linked to this account.');
    }
    const rows = await operationsApiRequest(`/api/timetable/teacher/${encodeURIComponent(faculty.id)}`);
    if (!Array.isArray(rows)) throw new Error('Your assigned timetable response was invalid.');
    window.currentFacultyTimetableEntries = rows;
}

async function syncLeavePlannerSectionTimetables() {
    const entries = [
        ...(Array.isArray(window.currentFacultyTimetableEntries) ? window.currentFacultyTimetableEntries : []),
        ...(Array.isArray(window.currentTimetableEntries) ? window.currentTimetableEntries : [])
    ];
    const sections = new Map();
    entries.forEach(entry => {
        if (!entry.sectionId) return;
        const semester = Number(entry.semester);
        const key = `${entry.sectionId}:${Number.isInteger(semester) && semester > 0 ? semester : ''}`;
        if (!sections.has(key)) sections.set(key, { sectionId: entry.sectionId, semester });
    });

    await Promise.all(Array.from(sections.entries()).map(async ([key, section]) => {
        const semesterQuery = Number.isInteger(section.semester) && section.semester > 0
            ? `?semester=${encodeURIComponent(section.semester)}`
            : '';
        const rows = await operationsApiRequest(
            `/api/timetable/section/${encodeURIComponent(section.sectionId)}${semesterQuery}`
        );
        if (!Array.isArray(rows)) throw new Error(`Timetable response was invalid for section ${section.sectionId}.`);
        leavePlannerSectionEntries[key] = rows;
    }));
}

async function syncFacultyLeavesFromBackend() {
    const query = currentUserRole === 'STUDENT'
        ? `?date=${encodeURIComponent(todayDateStr())}`
        : '';
    const rows = await operationsApiRequest(`/api/faculty-leaves${query}`);
    if (!Array.isArray(rows)) throw new Error('Faculty leave response was invalid.');
    facultyLeaves = rows;
    saveFacultyLeaves();
}

async function syncLeaveAndSubstitutionData() {
    await syncStaffDirectoryFromBackend();
    await syncSubstitutionsFromBackend();
    if (currentUserRole !== 'STUDENT') {
        await Promise.all([syncCoverageRequestsFromBackend(), syncFacultyLeavesFromBackend()]);
    } else {
        await syncFacultyLeavesFromBackend();
    }
}

async function saveCoverageRequestToBackend(request) {
    return operationsApiRequest('/api/operations/coverage', {
        method: 'POST',
        body: JSON.stringify({
            id: request.id,
            date: request.date,
            sectionName: request.section,
            day: request.day,
            periodIndex: request.pIdx,
            subjectName: request.subject || '',
            venueName: request.venue || '',
            absentStaff: request.absentStaff,
            reason: request.reason || '',
            status: request.status || 'OPEN',
            requestedBy: request.requestedBy || null,
            requestedAt: request.requestedAt || null,
            decidedAt: request.decidedAt || null,
            declinedAt: request.declinedAt || null,
            createdAt: request.createdAt || null
        })
    });
}

async function saveSubstitutionToBackend(substitution) {
    return operationsApiRequest('/api/operations/substitutions', {
        method: 'POST',
        body: JSON.stringify({
            id: substitution.id,
            date: substitution.date,
            sectionName: substitution.section,
            day: substitution.day,
            periodIndex: substitution.pIdx,
            originalFaculty: substitution.originalFaculty,
            substituteFaculty: substitution.substituteFaculty,
            reason: substitution.reason || '',
            assignedBy: substitution.assignedBy || '',
            assignedAt: substitution.assignedAt || null
        })
    });
}

function todayDateStr() {
    const d = new Date();
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function getTodayDayName() {
    const days = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
    return days[new Date().getDay()];
}

function substitutionKey(dateStr, section, day, pIdx) {
    return `${dateStr}__${section}__${day}__${pIdx}`;
}

// Only returns a substitution if "day" is today's actual weekday AND the stored
// date is today's exact date - so it naturally stops applying tomorrow, and next
// week's occurrence of the same weekday is unaffected.
function getSubstitutionFor(section, day, pIdx) {
    if (day !== getTodayDayName()) return null;
    const key = substitutionKey(todayDateStr(), section, day, pIdx);
    return substitutions[key] || null;
}

function canManageSubstitutions() {
    const role = getEffectiveRole();
    return role === 'ADMIN' || role === 'FACULTY';
}

function toggleSubstitutionUI() {
    const btn = document.getElementById('substitutionBtn');
    if (btn) btn.style.display = canManageSubstitutions() ? 'inline-flex' : 'none';
}

function normalizeSectionCompare(secStr) {
    return String(secStr || '').trim().replace(/\s+/g, ' ').toUpperCase();
}

function normalizeStaffCompare(nameStr) {
    return String(nameStr || '').replace(/^(dr|mr|mrs|ms|prof)\.?\s+/i, '').replace(/,.*$/, '').replace(/\s+/g, ' ').trim().toLowerCase();
}

function resolveLoggedInFacultyRecord() {
    let userInfo = null;
    try { userInfo = JSON.parse(localStorage.getItem('user_info') || 'null'); } catch (_) { }
    const uname = String((userInfo && userInfo.username) || localStorage.getItem('sece_logged_in_user') || '').trim().toLowerCase();
    const profile = window.currentFacultyProfile;
    if (profile && (!profile.userUsername || profile.userUsername.toLowerCase() === uname)) {
        return profile;
    }
    const uFullName = String((userInfo && userInfo.name) || '').trim();
    if (Array.isArray(staffDirectory) && staffDirectory.length > 0) {
        const byUser = staffDirectory.find(s =>
            (s.userUsername && String(s.userUsername).trim().toLowerCase() === uname) ||
            (s.employeeId && String(s.employeeId).trim().toLowerCase() === uname) ||
            (typeof buildGeneratedUsername === 'function' && buildGeneratedUsername('FACULTY', s.name) === uname)
        );
        if (byUser) return byUser;
        if (uFullName) {
            const normTarget = normalizeStaffCompare(uFullName);
            const byName = staffDirectory.find(s => {
                const n1 = normalizeStaffCompare(s.name);
                const n2 = normalizeStaffCompare(s.displayName);
                return (n1 && (n1 === normTarget || n1.includes(normTarget) || normTarget.includes(n1))) ||
                    (n2 && (n2 === normTarget || n2.includes(normTarget) || normTarget.includes(n2)));
            });
            if (byName) return byName;
        }
    }
    return uFullName ? { name: uFullName, displayName: uFullName, userUsername: uname, dept: '' } : null;
}

function isMatchingFaculty(candidateName, staffRec) {
    if (!candidateName || !staffRec) return false;
    const cNorm = normalizeStaffCompare(candidateName);
    const s1 = normalizeStaffCompare(staffRec.name);
    const s2 = normalizeStaffCompare(staffRec.displayName);
    if (!cNorm) return false;
    return (s1 && (cNorm === s1 || cNorm.includes(s1) || s1.includes(cNorm))) ||
        (s2 && (cNorm === s2 || cNorm.includes(s2) || s2.includes(cNorm)));
}

async function notifyClassStudentsViaEmail(eventType, details) {
    if (!details || !details.sectionName) return null;
    try {
        const res = await apiFetch('/api/operations/notify-class-leave-or-sub', {
            method: 'POST',
            body: JSON.stringify({
                eventType,
                sectionName: details.sectionName,
                date: details.date || todayDateStr(),
                day: details.day || getTodayDayName(),
                periodNumber: details.periodNumber || 1,
                subject: details.subject || '',
                venue: details.venue || '',
                originalFaculty: details.originalFaculty || '',
                substituteFaculty: details.substituteFaculty || '',
                reason: details.reason || ''
            })
        });
        if (!res.ok) return null;
        return await res.json();
    } catch (err) {
        console.warn('Email dispatch error:', err);
        return null;
    }
}

function renderStaffAvailability() {
    const tbody = document.getElementById('staffAvailabilityBody');
    const studentTbody = document.getElementById('studentFacultyAvailabilityBody');
    if (!tbody && !studentTbody) return;

    try {
        const canManage = canManageSubstitutions();
        const isFacultyOnly = currentUserRole === 'FACULTY';
        const myRec = isFacultyOnly ? resolveLoggedInFacultyRecord() : null;
        const dateStr = todayDateStr();

        if (tbody) tbody.innerHTML = '';
        if (studentTbody) studentTbody.innerHTML = '';

        if (!staffDirectory || staffDirectory.length === 0) {
            if (tbody) tbody.innerHTML = '<tr><td colspan="4" class="text-danger">DEBUG: staffDirectory is empty or undefined!</td></tr>';
            if (studentTbody) studentTbody.innerHTML = '<tr><td colspan="3" class="text-danger">DEBUG: staffDirectory is empty or undefined!</td></tr>';
            return;
        }

        staffDirectory.forEach((staff, idx) => {
            const dayKey = 'sece_staff_availability_' + dateStr;
            const daily = JSON.parse(localStorage.getItem(dayKey) || '{}');
            const onLeave = isStaffOnLeaveToday(staff.name);
            const isAvailable = !onLeave && daily[staff.name] !== false && staff.status === 'Available';
            const isSelfRow = isFacultyOnly && myRec && isMatchingFaculty(staff.name, myRec);
            const canToggleRow = currentUserRole === 'ADMIN' || isSelfRow;

            let statusBadge;
            if (onLeave) {
                statusBadge = '<span class="badge bg-danger me-1">Unavailable</span><span class="badge bg-warning text-dark"><i class="fa-solid fa-house-medical me-1"></i>On Leave</span>';
            } else if (isAvailable) {
                statusBadge = '<span class="badge bg-success">Available</span>';
            } else {
                statusBadge = '<span class="badge bg-secondary">Unavailable</span>';
            }

            if (tbody) {
                const tr = document.createElement('tr');
                tr.innerHTML = `
                    <td>${staff.displayName || staff.name}</td>
                    <td>${staff.displayName || staff.name}${isSelfRow ? ' <span class="badge bg-info text-dark ms-1">You</span>' : ''}</td>
                    <td>${staff.dept}</td>
                    <td>${statusBadge}</td>
                    <td class="text-center">
                        ${canManage && canToggleRow
                            ? `<button class="btn btn-sm ${isAvailable ? 'btn-outline-danger' : 'btn-outline-success'} py-0" onclick="toggleStaffAvailability(${idx})">${isAvailable ? 'Mark Unavailable' : 'Mark Available'}</button>`
                            : '<span class="text-muted small">View only</span>'}
                    </td>
                `;
                tbody.appendChild(tr);
            }

            if (studentTbody) {
                const tr2 = document.createElement('tr');
                tr2.innerHTML = `
                    <td class="align-middle">${staff.displayName || staff.name}</td>
                    <td class="align-middle">${staff.dept}</td>
                    <td class="align-middle">${statusBadge}</td>
                `;
                studentTbody.appendChild(tr2);
            }
        });
    } catch (e) {
        if (tbody) tbody.innerHTML = `<tr><td colspan="4" class="text-danger">DEBUG ERROR: ${e.message}</td></tr>`;
        if (studentTbody) studentTbody.innerHTML = `<tr><td colspan="3" class="text-danger">DEBUG ERROR: ${e.message}</td></tr>`;
    }
}

async function toggleStaffAvailability(idx) {
    if (!canManageSubstitutions()) {
        alert('Access denied. Only Faculty and Admin can update staff availability.');
        return;
    }
    const staffObj = staffDirectory[idx];
    if (!staffObj) return;
    if (currentUserRole === 'FACULTY') {
        const myRec = resolveLoggedInFacultyRecord();
        if (!myRec || !isMatchingFaculty(staffObj.name, myRec)) {
            alert('You can only submit or cancel leave for your own account.');
            return;
        }
    }
    const name = staffObj.name;
    const isLeave = isStaffOnLeaveToday(name);
    try {
        if (isLeave) {
            await cancelStaffLeave(name);
        } else {
            await syncFacultyAssignedPeriodsFromBackend(staffObj);
            await markStaffOnLeave(name, currentUserRole === 'FACULTY' ? 'Faculty on leave' : 'Admin marked as unavailable');
        }
    } catch (error) {
        console.error('Unable to update faculty leave:', error);
        showToast(
            error.leaveSaved ? 'Leave Saved with Update Errors' : 'Leave Update Failed',
            error.leaveSaved
                ? `The leave record was saved, but coverage or notifications could not be completed: ${error.message}`
                : error.message || 'Could not update faculty leave.'
        );
    }
}

// Fill the "Period to Cover" dropdown with today's periods for the currently viewed section
function parseSectionMeta(secStr) {
    const clean = String(secStr || '').trim().replace(/\s+/g, ' ');
    const parts = clean.split(' ').filter(Boolean);
    if (parts.length >= 3) {
        return { year: parts[0], dept: parts.slice(1, -1).join(' '), section: parts[parts.length - 1] };
    }
    return { year: '', dept: clean, section: clean };
}

// Fill the "Period to Cover" dropdown with today's periods (for FACULTY: strictly their own periods across classes)
function populateSubPeriodOptions() {
    const select = document.getElementById('subPeriodSelect');
    if (!select) return;
    const todayName = getTodayDayName();
    document.getElementById('substTodayLabel').innerText = `${todayName}, ${todayDateStr()}`;
    select.innerHTML = '';

    if (currentUserRole === 'FACULTY') {
        const myRec = resolveLoggedInFacultyRecord();
        const myName = myRec ? myRec.name : '';
        document.getElementById('substSectionLabel').innerText = myName || 'Your Schedule';
        const myPeriods = myName ? findTodaysPeriodsForStaff(myName) : [];
        window._facultyTodaySubPeriods = myPeriods;

        if (todayName === 'Sunday' || myPeriods.length === 0) {
            select.innerHTML = '<option value="">No periods assigned to you today</option>';
            document.getElementById('subOriginalFaculty').value = myName;
            return;
        }
        myPeriods.forEach((p, idx) => {
            const opt = document.createElement('option');
            opt.value = String(idx);
            opt.text = `Period ${p.pIdx + 1} - ${p.section} - ${p.subject || 'Period'}${p.venue ? ' (' + p.venue + ')' : ''}`;
            select.appendChild(opt);
        });
        onSubPeriodChange();
        return;
    }

    document.getElementById('substSectionLabel').innerText = currentSection;

    select.innerHTML = '';
    const dayData = (timetableData[currentSection] || timetableData['II CSE C'])[todayName] || [];

    if (todayName === 'Sunday' || dayData.length === 0) {
        select.innerHTML = '<option value="">No periods scheduled today</option>';
        document.getElementById('subOriginalFaculty').value = '';
        return;
    }

    dayData.forEach((p, idx) => {
        const opt = document.createElement('option');
        opt.value = idx;
        const subName = p.sub && p.sub.trim() !== '' && p.sub !== '-' ? p.sub.trim() : `FREE (Period ${idx + 1})`;
        opt.text = subName;
        opt.text = `Period ${idx + 1} - ${subName}`;
        select.appendChild(opt);
    });
    onSubPeriodChange();
}

function onSubPeriodChange() {
    const select = document.getElementById('subPeriodSelect');
    const pIdx = parseInt(select.value);
    if (isNaN(pIdx)) return;
    const idxVal = parseInt(select.value);
    if (isNaN(idxVal)) return;

    if (currentUserRole === 'FACULTY') {
        const myRec = resolveLoggedInFacultyRecord();
        const myPeriods = window._facultyTodaySubPeriods || [];
        const p = myPeriods[idxVal];
        document.getElementById('subOriginalFaculty').value = myRec ? myRec.name : '';
        if (p) {
            const meta = parseSectionMeta(p.section);
            if (document.getElementById('subDepartment')) document.getElementById('subDepartment').value = meta.dept;
            if (document.getElementById('subYear')) document.getElementById('subYear').value = meta.year;
            if (document.getElementById('subSection')) document.getElementById('subSection').value = meta.section;
            if (document.getElementById('subVenue')) document.getElementById('subVenue').value = p.venue || '';
        }
        return;
    }

    const todayName = getTodayDayName();
    const dayData = (timetableData[currentSection] || timetableData['II CSE C'])[todayName] || [];
    document.getElementById('subOriginalFaculty').value = dayData[pIdx] ? dayData[pIdx].faculty : '';
    const slot = dayData[idxVal];
    document.getElementById('subOriginalFaculty').value = slot ? slot.faculty : '';
    const meta = parseSectionMeta(currentSection);
    if (document.getElementById('subDepartment')) document.getElementById('subDepartment').value = meta.dept;
    if (document.getElementById('subYear')) document.getElementById('subYear').value = meta.year;
    if (document.getElementById('subSection')) document.getElementById('subSection').value = meta.section;
    if (document.getElementById('subVenue')) document.getElementById('subVenue').value = slot ? (slot.venue || '') : '';
}

function populateSubstituteFacultyOptions() {
    const select = document.getElementById('subSubstituteFaculty');
    if (!select) return;
    const myRec = currentUserRole === 'FACULTY' ? resolveLoggedInFacultyRecord() : null;
    const dateStr = todayDateStr();
    const daily = JSON.parse(localStorage.getItem('sece_staff_availability_' + dateStr) || '{}');
    const available = staffDirectory.filter(s =>
        s.status === 'Available' &&
        daily[s.name] !== false &&
        !isStaffOnLeaveToday(s.name) &&
        (!myRec || !isMatchingFaculty(s.name, myRec))
    );
    select.innerHTML = available.length
        ? available.map(s => `<option value="${s.name}">${s.name} (${s.dept})</option>`).join('')
        : '<option value="">No staff currently marked Available</option>';
}

async function handleArrangeSubstitution(e) {
    e.preventDefault();
    if (!canManageSubstitutions()) {
        alert('Access denied. Only Faculty and Admin can arrange substitutions.');
        return;
    }
    const todayName = getTodayDayName();
    if (todayName === 'Sunday') {
        alert('No classes scheduled on Sunday - nothing to substitute.');
        return;
    }
    const selVal = Number.parseInt(document.getElementById('subPeriodSelect').value, 10);
    if (!Number.isInteger(selVal) || selVal < 0) {
        alert('Please select a valid period.');
        return;
    }
    const substituteFaculty = document.getElementById('subSubstituteFaculty').value;
    if (!substituteFaculty) {
        alert('Please select an available substitute staff member.');
        return;
    }
    const reason = document.getElementById('subReason').value;
    let targetSection = currentSection;
    let pIdx = selVal;
    let originalFaculty = document.getElementById('subOriginalFaculty').value;
    let subjectName = '';
    let venueName = document.getElementById('subVenue')?.value || '';

        if (currentUserRole === 'FACULTY') {
            const myRec = resolveLoggedInFacultyRecord();
            const myPeriods = window._facultyTodaySubPeriods || [];
            const p = myPeriods[selVal];
            if (!p || !myRec) {
                alert('You can only arrange substitution for your own scheduled periods.');
                return;
            }
            targetSection = p.section;
            pIdx = p.pIdx;
            originalFaculty = myRec.name;
            subjectName = p.subject || '';
            venueName = venueName || p.venue || '';
            if (!isMatchingFaculty(originalFaculty, myRec)) {
                alert('You can only arrange substitution for your own period.');
                return;
            }
        } else {
            const dayData2 = (timetableData[targetSection] || {})[todayName] || [];
            const periodEntry = dayData2[pIdx] || {};
            subjectName = periodEntry.sub || '';
            venueName = venueName || periodEntry.venue || '';
        }

    const subNotifDate = todayDateStr();
    const periodEntry = ((timetableData[targetSection] || {})[todayName] || [])[pIdx] || {};
    const key = substitutionKey(subNotifDate, targetSection, todayName, pIdx);
    const substitution = {
        date: subNotifDate,
        section: targetSection,
        day: todayName,
        pIdx,
        originalFaculty,
        substituteFaculty,
        reason,
        assignedBy: localStorage.getItem('sece_logged_in_user') || currentUserRole,
        assignedAt: new Date().toISOString()
    };
    try {
        const saved = await saveSubstitutionToBackend(substitution);
        substitution.id = saved.id;
    } catch (error) {
        console.error('Unable to save substitution:', error);
        showToast('Substitution Not Saved', error.message || 'Could not save this substitution.');
        return;
    }
    substitutions[key] = substitution;
    saveSubstitutions();
    renderCoverageRequests();
    renderAdminLeaveNotifications();
    window.updateAnnouncementTicker?.();

    await savePeriodNotificationToAPI({
        date: subNotifDate,
        day: todayName,
        period: pIdx + 1,
        section: targetSection,
        originalFaculty,
        staff: substituteFaculty,
        subject: subjectName || periodEntry.sub || reason || 'Substitution',
        reason: reason || 'Substitution arranged',
        source: 'substitution'
    });

    const mailRes = await notifyClassStudentsViaEmail('SUBSTITUTION', {
        sectionName: targetSection,
        date: subNotifDate,
        day: todayName,
        periodNumber: pIdx + 1,
        subject: subjectName || periodEntry.sub || 'Scheduled Class',
        venue: venueName || periodEntry.venue || '',
        originalFaculty,
        substituteFaculty,
        reason: reason || 'Substitution arranged'
    });

    renderTimetableGrid();
    renderTodaysSubstitutions();
    document.getElementById('arrangeSubForm').reset();
    populateSubPeriodOptions();
    populateSubstituteFacultyOptions();

    const mailNote = mailRes && mailRes.totalRecipients > 0
        ? ` Emailed ${mailRes.totalRecipients} verified student(s) in ${targetSection}.`
        : ` Website Period Notification posted for ${targetSection} students.`;
    showToast('Substitute Assigned!', `${substituteFaculty} will cover Period ${pIdx + 1} (${targetSection}) today in place of ${originalFaculty}.${mailNote}`);
    window.refreshCoverageHistoryIfOpen?.();

    if (currentUserRole === 'FACULTY' && typeof window.openFacultyLeaveSubFormModal === 'function') {
        setTimeout(() => {
            window.openFacultyLeaveSubFormModal({ autoGenerated: true, focusDate: subNotifDate });
        }, 350);
    }
}

function renderTodaysSubstitutions() {
        const list = document.getElementById('todaysSubstitutionsList');
        if (!list) return;
        const todayName = getTodayDayName();
        const dateStr = todayDateStr();
        let filterSection = currentSection;
        if (currentUserRole === 'STUDENT') {
            if (typeof currentStudentRecord === 'function') {
                const rec = currentStudentRecord();
                if (rec && rec.sec) filterSection = rec.sec;
            }
        }

        const myRec = currentUserRole === 'FACULTY' ? resolveLoggedInFacultyRecord() : null;
        const relevant = Object.entries(substitutions).filter(([key, s]) => {
            if (s.date !== dateStr || s.day !== todayName) return false;
            if (currentUserRole === 'STUDENT') {
                return normalizeSectionCompare(s.section) === normalizeSectionCompare(filterSection);
            }
            if (currentUserRole === 'FACULTY' && myRec) {
                return isMatchingFaculty(s.originalFaculty, myRec)
                    || normalizeSectionCompare(s.section) === normalizeSectionCompare(currentSection);
            }
            return true;
        });

        if (relevant.length === 0) {
            list.innerHTML = '<li class="list-group-item bg-dark text-muted small">No substitutions arranged for today.</li>';
            return;
        }

        list.innerHTML = relevant.map(([key, s]) => {
            const canCancelThis = currentUserRole === 'ADMIN'
                || (currentUserRole === 'FACULTY' && myRec && isMatchingFaculty(s.originalFaculty, myRec));
            const leaveStatus = isStaffOnLeaveToday(s.originalFaculty)
                ? `<strong class="text-danger">${s.originalFaculty} is on leave</strong>. <strong class="text-success">${s.substituteFaculty}</strong> is substituted.`
                : `Period covered by <strong class="text-success">${s.substituteFaculty}</strong> (original faculty: <strong>${s.originalFaculty}</strong>).`;
            return `
                <li class="list-group-item bg-dark text-white d-flex justify-content-between align-items-center small">
                    <span><strong>${s.section}</strong> &bull; Period ${s.pIdx + 1}: ${leaveStatus}${s.reason ? ' - ' + s.reason : ''}</span>
                    ${canCancelThis ? `<button class="btn btn-sm btn-outline-danger py-0" onclick="cancelSubstitution('${key}')">Cancel</button>` : ''}
                </li>`;
        }).join('');
}

async function cancelSubstitution(key) {
    if (!canManageSubstitutions()) {
        alert('Access denied. Only Faculty and Admin can cancel substitutions.');
        return;
    }
    const cancelledSub = substitutions[key];
    if (currentUserRole === 'FACULTY' && cancelledSub) {
        const myRec = resolveLoggedInFacultyRecord();
        if (!myRec || !isMatchingFaculty(cancelledSub.originalFaculty, myRec)) {
            alert('You can only cancel substitutions for your own periods.');
            return;
        }
    }
    try {
        if (cancelledSub?.id) {
            await operationsApiRequest(`/api/operations/substitutions/${cancelledSub.id}`, { method: 'DELETE' });
        }
        const coverage = coverageRequests[key];
        if (coverage?.status === 'ACCEPTED') {
            const reopened = {
                ...coverage,
                status: 'OPEN',
                requestedBy: null,
                requestedAt: null
            };
            const saved = await saveCoverageRequestToBackend(reopened);
            coverageRequests[key] = { ...reopened, id: saved.id };
        }
        if (cancelledSub) {
            const cancelDate = cancelledSub.date || todayDateStr();
            await fetchPeriodNotificationsFromAPI();
            const notifications = purgeExpiredPeriodNotifications();
            const matching = notifications.filter(n =>
                n.date === cancelDate &&
                n.section === cancelledSub.section &&
                Number(n.period) === cancelledSub.pIdx + 1 &&
                n.source === 'substitution'
            );
            await Promise.all(matching.map(n => n._id ? deletePeriodNotificationFromAPI(n) : null));
            savePeriodNotifications(purgeExpiredPeriodNotifications());
        }
        delete substitutions[key];
        saveSubstitutions();
        saveCoverageRequests();
        renderCoverageRequests();
    } catch (error) {
        console.error('Unable to cancel substitution:', error);
        showToast('Cancellation Failed', error.message || 'Could not cancel this substitution.');
        return;
    }
    renderTimetableGrid();
    renderTodaysSubstitutions();
    window.updateAnnouncementTicker?.();
    window.refreshCoverageHistoryIfOpen?.();
    showToast('Substitution Cancelled', 'Reverted back to the original scheduled faculty for that period.');
}

// =========================
// STAFF LEAVE & REAL-TIME COVERAGE REQUESTS
// =========================
function loadCoverageRequests() {
    try {
        const saved = localStorage.getItem(COVERAGE_REQUESTS_KEY);
        return saved ? JSON.parse(saved) : {};
    } catch (error) {
        console.error('Unable to load coverage requests:', error);
        return {};
    }
}

function saveCoverageRequests() {
    localStorage.setItem(COVERAGE_REQUESTS_KEY, JSON.stringify(coverageRequests));
}

// Scan every section's schedule for any weekday (Monday..Saturday) and find every period this staff member teaches.
// Checks backend-loaded timetable (window.currentFacultyTimetableEntries / window.currentTimetableEntries), static timetableData, and saved personal timetable.
function findPeriodsForStaffOnDay(staffName, dayName) {
    if (!staffName || !dayName || String(dayName).toLowerCase() === 'sunday') return [];
    const results = [];
    const seen = new Set();
    const targetRec = staffDirectory.find(staff => isMatchingFaculty(staffName, staff))
        || { name: staffName, displayName: staffName };

    const timetableEntries = [
        ...(Array.isArray(window.currentFacultyTimetableEntries) ? window.currentFacultyTimetableEntries : []),
        ...(Array.isArray(window.currentTimetableEntries) ? window.currentTimetableEntries : [])
    ];
    if (timetableEntries.length > 0) {
        timetableEntries.forEach(entry => {
            const matchesTeacherId = targetRec.id && entry.teacherId && String(targetRec.id) === String(entry.teacherId);
            if (!matchesTeacherId && !isMatchingFaculty(entry.teacherName, targetRec)) return;
            if (String(entry.day || '').toLowerCase() !== String(dayName).toLowerCase()) return;
            const slotNumber = Number(entry.slotNumber);
            if (!Number.isInteger(slotNumber) || slotNumber < 1 || slotNumber > 7) return;
            const pIdx = slotNumber - 1;
            const section = entry.sectionName || entry.section || '';
            if (!section) return;
            const key = `${normalizeSectionCompare(section)}_${pIdx}`;
            if (seen.has(key)) return;
            seen.add(key);
            results.push({
                section,
                sectionId: entry.sectionId || '',
                semester: entry.semester || '',
                day: dayName,
                pIdx,
                subject: entry.subjectName || entry.subjectCode || '',
                venue: entry.roomNumber || entry.labName || ''
            });
        });
    }

    Object.keys(timetableData).forEach(section => {
        const dayData = timetableData[section] && timetableData[section][dayName];
        if (!dayData) return;
        dayData.forEach((p, pIdx) => {
            if (!p || !p.faculty) return;
            if (!p.faculty.includes(staffName) && !isMatchingFaculty(p.faculty, targetRec)) return;
            const key = `${normalizeSectionCompare(section)}_${pIdx}`;
            if (seen.has(key)) return;
            seen.add(key);
            results.push({ section, day: dayName, pIdx, subject: p.sub, venue: p.venue });
        });
    });

    const myRec = resolveLoggedInFacultyRecord();
    if (myRec && isMatchingFaculty(staffName, myRec)) {
        try {
            const saved = JSON.parse(localStorage.getItem(_getFacultyTTKey()) || '{}');
            const dayCells = saved[dayName] || {};
            const colToPIdx = { P1: 0, P2: 1, P3: 2, P4: 3, P5: 4, P6: 5, P7: 6 };
            Object.entries(colToPIdx).forEach(([colKey, pIdx]) => {
                const raw = String(dayCells[colKey] || '').trim();
                if (!raw || /^free$/i.test(raw)) return;
                const parts = raw.split(',').map(x => x.trim()).filter(Boolean);
                let subj = '', secName = '', ven = '';
                if (parts.length >= 3) {
                    subj = parts[0]; secName = parts[1]; ven = parts[2];
                } else if (parts.length === 2) {
                    if (/^(I|II|III|IV)\s+/i.test(parts[0])) { secName = parts[0]; ven = parts[1]; }
                    else { subj = parts[0]; secName = parts[1]; }
                } else {
                    secName = parts[0];
                }
                if (secName) {
                    const key = `${normalizeSectionCompare(secName)}_${pIdx}`;
                    if (!seen.has(key)) {
                        seen.add(key);
                        const sectionEntry = timetableEntries.find(entry =>
                            normalizeSectionCompare(entry.sectionName || entry.section) === normalizeSectionCompare(secName)
                        );
                        results.push({
                            section: secName,
                            sectionId: sectionEntry?.sectionId || '',
                            semester: sectionEntry?.semester || '',
                            day: dayName,
                            pIdx,
                            subject: subj || 'Scheduled Period',
                            venue: ven
                        });
                    }
                }
            });
        } catch (_) { }
    }

    return results.sort((a, b) => a.pIdx - b.pIdx);
}

// Scan every section's schedule for today and find every period this staff member teaches.
function findTodaysPeriodsForStaff(staffName) {
    return findPeriodsForStaffOnDay(staffName, getTodayDayName());
}

function getMyStaffIdentity() {
    if (currentUserRole === 'FACULTY') {
        const rec = resolveLoggedInFacultyRecord();
        if (rec && rec.name) return rec.name;
    }
    const username = localStorage.getItem('sece_logged_in_user');
    if (!username) return null;
    return localStorage.getItem('sece_staff_identity_' + username.toLowerCase()) || null;
}

function setMyStaffIdentity(name) {
    const username = localStorage.getItem('sece_logged_in_user');
    if (!username) return;
    localStorage.setItem('sece_staff_identity_' + username.toLowerCase(), name);
}

function populateStaffIdentityDropdown() {
    const select = document.getElementById('myStaffIdentitySelect');
    if (!select) return;
    if (getEffectiveRole() === 'FACULTY') {
        const myRec = resolveLoggedInFacultyRecord();
        if (myRec && myRec.name) {
            select.innerHTML = `<option value="${myRec.name}" selected>${myRec.name}${myRec.dept ? ' (' + myRec.dept + ')' : ''}</option>`;
            select.value = myRec.name;
            select.disabled = true;
            setMyStaffIdentity(myRec.name);
            return;
        }
        select.innerHTML = '<option value="">Faculty profile unavailable - refresh or contact an administrator</option>';
        select.value = '';
        select.disabled = true;
        return;
    }
    select.disabled = false;
    const saved = getMyStaffIdentity();
    select.innerHTML = '<option value="">-- Select your name --</option>' +
        staffDirectory.map(s => `<option value="${s.name}" ${s.name === saved ? 'selected' : ''}>${s.name} (${s.dept})</option>`).join('');
}

function onStaffIdentityChange() {
    if (currentUserRole === 'FACULTY') {
        populateStaffIdentityDropdown();
        updateLeaveButtonState();
        return;
    }
    const select = document.getElementById('myStaffIdentitySelect');
    if (select.value) setMyStaffIdentity(select.value);
    updateLeaveButtonState();
}

async function markStaffOnLeave(name, reason) {
    const staffIdx = staffDirectory.findIndex(s => s.name === name);
    const dateStr = todayDateStr();
    const staff = staffDirectory[staffIdx];
    if (!staff?.id) {
        throw new Error('Could not find this faculty member in the server directory. Refresh and try again.');
    }

    let leaveSaved = false;
    try {
        const leave = await operationsApiRequest('/api/faculty-leaves', {
            method: 'POST',
            body: JSON.stringify({ teacherId: staff.id, date: dateStr, reason })
        });
        leaveSaved = true;
        facultyLeaves = facultyLeaves.filter(item =>
            !(String(item.teacherId) === String(staff.id) && item.date === dateStr)
        );
        facultyLeaves.push(leave);
        saveFacultyLeaves();

        staff.status = 'Unavailable';
        saveStaffDirectory();
        const dayKey = 'sece_staff_availability_' + dateStr;
        const daily = JSON.parse(localStorage.getItem(dayKey) || '{}');
        daily[name] = false;
        localStorage.setItem(dayKey, JSON.stringify(daily));

        localStorage.setItem(leaveStateKey(name), 'true');

        const periods = findTodaysPeriodsForStaff(name);
        for (const p of periods) {
            const key = substitutionKey(dateStr, p.section, p.day, p.pIdx);
            const request = coverageRequests[key] || {
                date: dateStr,
                section: p.section,
                day: p.day,
                pIdx: p.pIdx,
                subject: p.subject,
                venue: p.venue,
                absentStaff: name,
                status: 'OPEN',
                requestedBy: null,
                createdAt: new Date().toISOString()
            };
            request.reason = reason;
            coverageRequests[key] = await saveCoverageRequestToBackend(request);
            coverageRequests[key] = {
                ...request,
                id: coverageRequests[key].id,
                date: request.date,
                section: request.section,
                day: request.day,
                pIdx: request.pIdx,
                subject: request.subject,
                venue: request.venue,
                absentStaff: request.absentStaff,
                status: request.status,
                requestedBy: request.requestedBy
            };
        }
        saveCoverageRequests();

        await Promise.all(periods.map(async p => {
            await savePeriodNotificationToAPI({
                date: dateStr,
                day: p.day,
                period: p.pIdx + 1,
                section: p.section,
                originalFaculty: name,
                staff: 'Coverage pending',
                subject: `${reason || 'Faculty on leave'} - Period open for substitution.`,
                reason: `${reason || 'Faculty on leave'} - Period open for substitution.`,
                source: 'leave'
            });
            await notifyClassStudentsViaEmail('ABSENT', {
                sectionName: p.section,
                date: dateStr,
                day: p.day,
                periodNumber: p.pIdx + 1,
                subject: p.subject || 'Scheduled Period',
                venue: p.venue || '',
                originalFaculty: name,
                substituteFaculty: '',
                reason: reason || 'Faculty on leave'
            });
        }));

        renderStaffAvailability();
        populateSubstituteFacultyOptions();
        renderCoverageRequests();
        updateLeaveButtonState();

        showToast('Marked as On Leave',
            periods.length
                ? `${name} is on leave today. ${periods.length} period(s) flagged for coverage; affected class students and staff have been notified.`
                : `${name} is marked on leave today (no periods scheduled).`
        );
    } catch (error) {
        const failure = new Error(error.message || 'Could not complete the leave workflow.');
        failure.leaveSaved = leaveSaved;
        throw failure;
    }
}

async function cancelStaffLeave(name) {
    const dateStr = todayDateStr();
    const staff = staffDirectory.find(item => isMatchingFaculty(item.name, { name, displayName: name }));
    const leave = facultyLeaves.find(item =>
        item.date === dateStr &&
        (String(item.teacherId) === String(staff?.id) ||
            isMatchingFaculty(item.staffName, { name, displayName: name }))
    );
    if (leave?.id) {
        await operationsApiRequest(`/api/faculty-leaves/${leave.id}`, { method: 'DELETE' });
    }
    facultyLeaves = facultyLeaves.filter(item => item !== leave);
    saveFacultyLeaves();

    localStorage.removeItem(leaveStateKey(name));

    const dayKey = 'sece_staff_availability_' + dateStr;
    const daily = JSON.parse(localStorage.getItem(dayKey) || '{}');
    delete daily[name];
    localStorage.setItem(dayKey, JSON.stringify(daily));

    const staffIdx = staffDirectory.findIndex(s => s.name === name);
    if (staffIdx > -1) staffDirectory[staffIdx].status = 'Available';
    saveStaffDirectory();

    let removedCount = 0;
    for (const key of Object.keys(coverageRequests)) {
        const req = coverageRequests[key];
        if (req.absentStaff === name && req.date === dateStr && req.status === 'OPEN') {
            if (req.id) {
                await operationsApiRequest(`/api/operations/coverage/${req.id}`, { method: 'DELETE' });
            }
            delete coverageRequests[key];
            removedCount++;
        }
    }
    saveCoverageRequests();

    // Force refresh from API to guarantee we have the IDs
    await fetchPeriodNotificationsFromAPI();
    const notifArr = purgeExpiredPeriodNotifications();
    // Find matching notifications and delete them from the backend API
    const toDelete = notifArr.filter(n => (n.source === 'leave' && n.originalFaculty === name && n.date === dateStr));
    await Promise.all(toDelete.map(n => deletePeriodNotificationFromAPI(n)));

    const cleaned = purgeExpiredPeriodNotifications(); // Re-purge after delete updates cache
    savePeriodNotifications(cleaned);

    renderStaffAvailability();
    populateSubstituteFacultyOptions();
    renderCoverageRequests();
    updateLeaveButtonState();

    showToast('Leave Cancelled',
        removedCount > 0
            ? `${name}'s leave has been cancelled. ${removedCount} open coverage request(s) removed.`
            : `${name}'s leave has been cancelled.`
    );
}

window.markMyselfOnLeave = async function () {
    if (!canManageSubstitutions()) {
        alert('Only Faculty and Admin can mark themselves on leave.');
        return;
    }
    let name = currentUserRole === 'FACULTY'
        ? (resolveLoggedInFacultyRecord()?.name || '')
        : (document.getElementById('myStaffIdentitySelect')?.value || '');
    if (!name) {
        alert(currentUserRole === 'FACULTY'
            ? 'Could not resolve your faculty profile. Please ensure your account is linked to a faculty record.'
            : 'Please select which staff member you are first.');
        return;
    }
    try {
        await syncStaffDirectoryFromBackend();
        const staff = staffDirectory.find(item => isMatchingFaculty(item.name, { name, displayName: name }));
        if (!staff?.id) {
            throw new Error('Could not find this faculty member in the server directory.');
        }
        name = staff.name;
        await syncFacultyAssignedPeriodsFromBackend(staff);
        setMyStaffIdentity(name);
        const reason = document.getElementById('leaveReasonInput').value || 'On Leave';
        await markStaffOnLeave(name, reason);
    } catch (error) {
        console.error('Unable to save faculty leave:', error);
        showToast(
            error.leaveSaved ? 'Leave Saved with Update Errors' : 'Leave Not Saved',
            error.leaveSaved
                ? `The leave record was saved, but coverage or notifications could not be completed: ${error.message}`
                : error.message || 'Could not save your leave. Please try again.'
        );
        return;
    }
    document.getElementById('leaveReasonInput').value = '';
}

window.cancelMyLeave = async function () {
    if (!canManageSubstitutions()) {
        alert('Only Faculty and Admin can cancel their leave.');
        return;
    }
    const name = currentUserRole === 'FACULTY'
        ? (resolveLoggedInFacultyRecord()?.name || '')
        : (getMyStaffIdentity() || document.getElementById('myStaffIdentitySelect')?.value);
    if (!name) {
        alert('No staff identity found.');
        return;
    }
    try {
        await cancelStaffLeave(name);
    } catch (error) {
        console.error('Unable to cancel faculty leave:', error);
        showToast('Leave Cancellation Failed', error.message || 'Could not cancel this leave.');
    }
}

// Dynamically updates the leave action button group
function updateLeaveButtonState() {
    const container = document.getElementById('leaveActionBtnGroup');
    if (!container) return;
    const name = getMyStaffIdentity() || document.getElementById('myStaffIdentitySelect')?.value;
    if (!name || !isStaffOnLeaveToday(name)) {
        container.innerHTML = `
            <button type="button" class="btn btn-sm btn-danger fw-bold"
                    onclick="window.markMyselfOnLeave()" id="markLeaveBtn">
                <i class="fa-solid fa-house-medical me-1"></i> I'm on Leave Today
            </button>`;
    } else {
        container.innerHTML = `
            <span class="badge bg-danger me-2 align-self-center px-3 py-2">
                <i class="fa-solid fa-house-medical me-1"></i> On Leave Today
            </span>
            <button type="button" class="btn btn-sm btn-warning fw-bold"
                    onclick="window.cancelMyLeave()" id="cancelLeaveBtn">
                <i class="fa-solid fa-rotate-left me-1"></i> Cancel My Leave
            </button>`;
    }
}

const LEAVE_PLANNER_TIMINGS = [
    '08.40 - 09.40',
    '09.40 - 10.40',
    '11.00 - 12.00',
    '12.00 - 01.00',
    '01.40 - 02.30',
    '02.30 - 03.20',
    '03.20 - 04.10'
];

function _weekdayNameFromDateStr(dateStr) {
    if (!dateStr) return '';
    const d = new Date(`${dateStr}T00:00:00`);
    if (Number.isNaN(d.getTime())) return '';
    return ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'][d.getDay()] || '';
}

function _enumerateLeaveDates(fromStr, toStr) {
    if (!fromStr) return [];
    const endStr = (toStr && toStr >= fromStr) ? toStr : fromStr;
    const dates = [];
    const cur = new Date(`${fromStr}T00:00:00`);
    const end = new Date(`${endStr}T00:00:00`);
    if (Number.isNaN(cur.getTime()) || Number.isNaN(end.getTime())) return [];
    let guard = 0;
    while (cur <= end && guard < 62) {
        const iso = `${cur.getFullYear()}-${String(cur.getMonth() + 1).padStart(2, '0')}-${String(cur.getDate()).padStart(2, '0')}`;
        const isSunday = cur.getDay() === 0;
        if (!isSunday || fromStr === endStr) {
            dates.push(iso);
        }
        cur.setDate(cur.getDate() + 1);
        guard++;
    }
    return dates;
}

function _findFacultyBusySlotNote(staffRec, dateStr, dayName, pIdx) {
    if (!staffRec || !dayName || String(dayName).toLowerCase() === 'sunday') return '';
    const slotNum = pIdx + 1;
    const ttEntries = Array.isArray(window.currentTimetableEntries) ? window.currentTimetableEntries : [];
    const busyEntry = ttEntries.find(e =>
        Number(e.slotNumber) === slotNum &&
        String(e.day || '').toLowerCase() === String(dayName).toLowerCase() &&
        ((staffRec.id && e.teacherId && String(staffRec.id) === String(e.teacherId)) || isMatchingFaculty(e.teacherName, staffRec))
    );
    if (busyEntry) {
        return `Class: ${busyEntry.sectionName || busyEntry.section || 'Scheduled'}`;
    }
    for (const sec of Object.keys(timetableData || {})) {
        const slot = timetableData[sec]?.[dayName]?.[pIdx];
        if (slot && slot.faculty && isMatchingFaculty(slot.faculty, staffRec)) {
            return `Class: ${sec}`;
        }
    }
    const existingSub = Object.values(substitutions || {}).find(s =>
        s.date === dateStr && Number(s.pIdx) === Number(pIdx) && isMatchingFaculty(s.substituteFaculty, staffRec)
    );
    if (existingSub) {
        return `Already Subbing: ${existingSub.section}`;
    }
    return '';
}

function _getLeavePlannerSubstituteOptionsHtml(dateStr, dayName, pIdx, selfRec, selectedName = '') {
    const candidates = (Array.isArray(staffDirectory) ? staffDirectory : []).filter(s => {
        if (selfRec && isMatchingFaculty(s.name, selfRec)) return false;
        if (isStaffOnLeaveOnDate(s.name, dateStr)) return false;
        return true;
    }).map(s => {
        const busyNote = _findFacultyBusySlotNote(s, dateStr, dayName, pIdx);
        return { staff: s, busyNote };
    }).sort((a, b) => {
        if (Boolean(a.busyNote) !== Boolean(b.busyNote)) return a.busyNote ? 1 : -1;
        return String(a.staff.name || '').localeCompare(String(b.staff.name || ''));
    });

    const opts = ['<option value="">-- No Substitution (Leave Only) --</option>'];
    candidates.forEach(({ staff, busyNote }) => {
        const isSel = selectedName && isMatchingFaculty(selectedName, staff);
        const deptTag = staff.dept ? ` (${staff.dept})` : '';
        const statusTag = busyNote ? ` [Busy: ${busyNote}]` : '';
        opts.push(`<option value="${escapeHtml(staff.name)}" ${isSel ? 'selected' : ''}>${escapeHtml(staff.name + deptTag + statusTag)}</option>`);
    });
    return opts.join('');
}

window.setLeavePlannerToday = function () {
    const today = todayDateStr();
    const fromEl = document.getElementById('leaveFromDateInput');
    const toEl = document.getElementById('leaveToDateInput');
    if (fromEl) fromEl.value = today;
    if (toEl) toEl.value = today;
    window.onLeaveDateRangeChange?.('today');
};

window.onLeaveDateRangeChange = function (changedField) {
    const fromEl = document.getElementById('leaveFromDateInput');
    const toEl = document.getElementById('leaveToDateInput');
    const badge = document.getElementById('leaveDateRangeSummaryBadge');
    const today = todayDateStr();
    if (!fromEl || !toEl) return;

    if (!fromEl.value) fromEl.value = today;
    if (!toEl.value || changedField === 'from' && toEl.value < fromEl.value) {
        toEl.value = fromEl.value;
    }
    if (toEl.value < fromEl.value) {
        toEl.value = fromEl.value;
    }

    const dates = _enumerateLeaveDates(fromEl.value, toEl.value);
    if (badge) {
        if (fromEl.value === toEl.value) {
            const wd = _weekdayNameFromDateStr(fromEl.value);
            badge.className = 'badge bg-info text-dark';
            badge.innerText = `1 Day (${wd || 'Selected'})`;
        } else {
            badge.className = 'badge bg-warning text-dark';
            badge.innerText = `Long Leave: ${dates.length} Working Day(s)`;
        }
    }
    window.renderLeaveDatePeriodsPreview?.();
};

window.renderLeaveDatePeriodsPreview = function () {
    const container = document.getElementById('leavePeriodsPlannerContainer');
    if (!container) return;

    const myRec = resolveLoggedInFacultyRecord();
    if (!myRec || !myRec.name) {
        container.innerHTML = '<div class="text-warning small">Faculty profile unavailable. Refresh or log in as Faculty.</div>';
        return;
    }

    const fromEl = document.getElementById('leaveFromDateInput');
    const toEl = document.getElementById('leaveToDateInput');
    const fromStr = fromEl?.value || todayDateStr();
    const toStr = (toEl?.value && toEl.value >= fromStr) ? toEl.value : fromStr;
    if (fromEl && !fromEl.value) fromEl.value = fromStr;
    if (toEl && !toEl.value) toEl.value = toStr;

    const dates = _enumerateLeaveDates(fromStr, toStr);
    if (dates.length === 0) {
        container.innerHTML = '<div class="text-warning small">Select valid working dates (From Date to To Date).</div>';
        return;
    }

    const rowsHtml = [];
    let totalPeriods = 0;

    dates.forEach(dateStr => {
        const dayName = _weekdayNameFromDateStr(dateStr);
        const periods = findPeriodsForStaffOnDay(myRec.name, dayName);
        if (!periods.length) {
            rowsHtml.push(`
                <tr>
                    <td class="text-nowrap"><strong>${escapeHtml(dateStr)}</strong><br><small class="text-muted">${escapeHtml(dayName)}</small></td>
                    <td colspan="4" class="text-muted fst-italic">No classes scheduled on this date (Leave Only)</td>
                </tr>
            `);
            return;
        }
        periods.forEach(p => {
            totalPeriods++;
            const subKey = substitutionKey(dateStr, p.section, dayName, p.pIdx);
            const existingSub = substitutions[subKey];
            const timing = LEAVE_PLANNER_TIMINGS[p.pIdx] || '-';
            const optionsHtml = _getLeavePlannerSubstituteOptionsHtml(
                dateStr,
                dayName,
                p.pIdx,
                myRec,
                existingSub?.substituteFaculty || ''
            );
            rowsHtml.push(`
                <tr>
                    <td class="text-nowrap"><strong>${escapeHtml(dateStr)}</strong><br><small class="text-info">${escapeHtml(dayName)}</small></td>
                    <td class="text-nowrap"><strong>Period ${p.pIdx + 1}</strong><br><small class="text-muted">${escapeHtml(timing)}</small></td>
                    <td><span class="badge bg-secondary">${escapeHtml(p.section)}</span>${p.venue ? `<br><small class="text-muted">${escapeHtml(p.venue)}</small>` : ''}</td>
                    <td>${escapeHtml(p.subject || '-')}</td>
                    <td style="min-width:210px;">
                        <select class="form-select form-select-sm bg-dark text-white border-secondary leave-planner-sub-select"
                                data-date="${escapeHtml(dateStr)}"
                                data-day="${escapeHtml(dayName)}"
                                data-section="${escapeHtml(p.section)}"
                                data-pidx="${p.pIdx}"
                                data-subject="${escapeHtml(p.subject || '')}"
                                data-venue="${escapeHtml(p.venue || '')}">
                            ${optionsHtml}
                        </select>
                        ${existingSub ? `<small class="text-success d-block mt-1"><i class="fa-solid fa-check-circle me-1"></i>Saved: ${escapeHtml(existingSub.substituteFaculty)}</small>` : ''}
                    </td>
                </tr>
            `);
        });
    });

    const summaryBar = `<div class="d-flex justify-content-between align-items-center mb-2 small text-info">
        <span><i class="fa-solid fa-list-check me-1"></i>Showing <strong>${dates.length}</strong> date(s) &bull; <strong>${totalPeriods}</strong> scheduled period(s)</span>
        <span class="text-muted">${totalPeriods > 0 ? 'Assign substitute faculty where needed, or leave blank for Leave Form alone' : 'No classes affected — generate Leave Form alone'}</span>
    </div>`;

    container.innerHTML = `${summaryBar}
        <div class="table-responsive" style="max-height: 260px; overflow-y: auto;">
            <table class="table table-dark table-striped table-sm align-middle mb-0">
                <thead class="table-secondary sticky-top">
                    <tr>
                        <th>Date</th>
                        <th>Period &amp; Time</th>
                        <th>Class / Venue</th>
                        <th>Subject</th>
                        <th>Substitute Faculty (Optional)</th>
                    </tr>
                </thead>
                <tbody>${rowsHtml.join('')}</tbody>
            </table>
        </div>`;
};

window.renderMyUpcomingLeavesList = function () {
    const listEl = document.getElementById('myUpcomingLeavesList');
    if (!listEl) return;
    const myRec = resolveLoggedInFacultyRecord();
    if (!myRec) {
        listEl.innerHTML = '';
        return;
    }
    const myLeaves = (Array.isArray(facultyLeaves) ? facultyLeaves : [])
        .filter(lv =>
            (myRec.id && String(lv.teacherId) === String(myRec.id)) ||
            isMatchingFaculty(lv.staffName, myRec)
        )
        .slice()
        .sort((a, b) => String(a.date || '').localeCompare(String(b.date || '')));

    if (myLeaves.length === 0) {
        listEl.innerHTML = '<li class="list-group-item bg-dark text-muted small">No saved leave dates yet. Use the date picker above to apply for Today, Earlier, or Long Leave.</li>';
        return;
    }

    const firstDate = myLeaves[0].date;
    const lastDate = myLeaves[myLeaves.length - 1].date;
    const rangeActionHtml = myLeaves.length > 1
        ? `<li class="list-group-item bg-dark border-info d-flex justify-content-between align-items-center flex-wrap gap-2 small">
                <span class="text-info"><i class="fa-solid fa-layer-group me-1"></i> Combined Leave Range: <strong>${escapeHtml(firstDate)}</strong> to <strong>${escapeHtml(lastDate)}</strong> (${myLeaves.length} day(s))</span>
                <button type="button" class="btn btn-xs btn-outline-warning py-0 px-2" onclick="window.openFacultyLeaveSubFormModal({ focusDate: '${escapeHtml(firstDate)}', toDate: '${escapeHtml(lastDate)}', scope: 'RANGE' })">
                    <i class="fa-solid fa-file-pdf me-1"></i> Full Range Form
                </button>
           </li>`
        : '';

    const itemsHtml = myLeaves.map(lv => {
        const dayName = _weekdayNameFromDateStr(lv.date);
        const daySubs = Object.values(substitutions || {}).filter(s =>
            s.date === lv.date && isMatchingFaculty(s.originalFaculty, myRec)
        );
        const subBadge = daySubs.length > 0
            ? `<span class="badge bg-success">${daySubs.length} Sub(s) Arranged</span>`
            : '<span class="badge bg-secondary">Leave Only</span>';
        return `<li class="list-group-item bg-dark text-white small d-flex justify-content-between align-items-center flex-wrap gap-2">
            <div>
                <strong>${escapeHtml(lv.date)}</strong> <span class="text-info">(${escapeHtml(dayName)})</span>
                ${lv.reason ? ` &mdash; <span class="text-warning">${escapeHtml(lv.reason)}</span>` : ''}
                <div class="mt-1">${subBadge}</div>
            </div>
            <div class="d-flex gap-1">
                <button type="button" class="btn btn-xs btn-outline-warning py-0 px-2" onclick="window.openFacultyLeaveSubFormModal({ focusDate: '${escapeHtml(lv.date)}', toDate: '${escapeHtml(lv.date)}', scope: 'DATE' })">
                    <i class="fa-solid fa-file-lines me-1"></i> Form
                </button>
                <button type="button" class="btn btn-xs btn-outline-danger py-0 px-2" onclick="window.cancelPlannedLeaveDate('${escapeHtml(String(lv.id || ''))}', '${escapeHtml(lv.date)}')">
                    Cancel
                </button>
            </div>
        </li>`;
    }).join('');

    listEl.innerHTML = rangeActionHtml + itemsHtml;
};

window.cancelPlannedLeaveDate = async function (leaveId, dateStr) {
    if (!canManageSubstitutions()) return;
    const myRec = resolveLoggedInFacultyRecord();
    if (dateStr === todayDateStr() && myRec?.name) {
        await cancelStaffLeave(myRec.name);
        window.renderMyUpcomingLeavesList?.();
        window.renderLeaveDatePeriodsPreview?.();
        return;
    }
    try {
        if (leaveId) {
            await operationsApiRequest(`/api/faculty-leaves/${encodeURIComponent(leaveId)}`, { method: 'DELETE' });
        }
        facultyLeaves = facultyLeaves.filter(lv => String(lv.id) !== String(leaveId) && lv.date !== dateStr);
        saveFacultyLeaves();

        for (const key of Object.keys(coverageRequests)) {
            const req = coverageRequests[key];
            if (req.date === dateStr && req.status === 'OPEN' && myRec && isMatchingFaculty(req.absentStaff, myRec)) {
                if (req.id) {
                    await operationsApiRequest(`/api/operations/coverage/${req.id}`, { method: 'DELETE' }).catch(() => {});
                }
                delete coverageRequests[key];
            }
        }
        saveCoverageRequests();
        window._coverageHistoryCache = null;
        window.renderMyUpcomingLeavesList?.();
        window.renderLeaveDatePeriodsPreview?.();
        window.updateLeaveButtonState?.();
        showToast('Leave Cancelled', `Cancelled planned leave for ${dateStr}.`);
    } catch (error) {
        showToast('Cancel Failed', error.message || 'Could not cancel this leave date.');
    }
};

window.submitPlannedFacultyLeave = async function (withSubstitutions = true) {
    if (!canManageSubstitutions()) {
        alert('Only Faculty and Admin can apply for leave.');
        return;
    }
    const myRec = currentUserRole === 'FACULTY'
        ? resolveLoggedInFacultyRecord()
        : staffDirectory.find(s => s.name === (document.getElementById('myStaffIdentitySelect')?.value || ''));
    if (!myRec?.name) {
        alert('Could not resolve your faculty profile.');
        return;
    }

    const fromEl = document.getElementById('leaveFromDateInput');
    const toEl = document.getElementById('leaveToDateInput');
    const reasonEl = document.getElementById('leaveReasonInput');
    const fromDate = fromEl?.value || todayDateStr();
    const toDate = (toEl?.value && toEl.value >= fromDate) ? toEl.value : fromDate;
    const reason = (reasonEl?.value || '').trim() || 'On Leave';

    const targetDates = _enumerateLeaveDates(fromDate, toDate);
    if (targetDates.length === 0) {
        alert('Please select valid working dates for leave.');
        return;
    }

    try {
        await syncStaffDirectoryFromBackend();
        const staff = staffDirectory.find(item =>
            (myRec.id && String(item.id) === String(myRec.id)) ||
            isMatchingFaculty(item.name, myRec)
        );
        if (!staff?.id) {
            throw new Error('Could not find this faculty member in the server directory.');
        }
        await syncFacultyAssignedPeriodsFromBackend(staff);

        const batchRes = await operationsApiRequest('/api/faculty-leaves/batch', {
            method: 'POST',
            body: JSON.stringify({
                teacherId: staff.id,
                fromDate,
                toDate,
                reason,
                includeSundays: fromDate === toDate
            })
        });

        const savedLeaves = Array.isArray(batchRes?.leaves) ? batchRes.leaves : [];
        const savedDateSet = new Set(savedLeaves.map(lv => String(lv.date || '')));
        facultyLeaves = facultyLeaves.filter(item =>
            !(String(item.teacherId) === String(staff.id) && savedDateSet.has(String(item.date || '')))
        ).concat(savedLeaves);
        saveFacultyLeaves();

        if (savedDateSet.has(todayDateStr())) {
            staff.status = 'Unavailable';
            saveStaffDirectory();
            const dayKey = 'sece_staff_availability_' + todayDateStr();
            const daily = JSON.parse(localStorage.getItem(dayKey) || '{}');
            daily[staff.name] = false;
            localStorage.setItem(dayKey, JSON.stringify(daily));
            localStorage.setItem(leaveStateKey(staff.name), 'true');
        }

        const subSelects = Array.from(document.querySelectorAll('#leavePeriodsPlannerContainer .leave-planner-sub-select'));
        const chosenRows = withSubstitutions
            ? subSelects.filter(sel => sel.value && sel.value.trim() !== '')
            : [];

        const savedSubs = [];
        for (const sel of chosenRows) {
            const subDate = sel.dataset.date || '';
            const dayName = sel.dataset.day || _weekdayNameFromDateStr(subDate);
            const section = sel.dataset.section || '';
            const pIdx = Number.parseInt(sel.dataset.pidx, 10);
            const subject = sel.dataset.subject || '';
            const venue = sel.dataset.venue || '';
            const substituteFaculty = sel.value.trim();
            if (!subDate || !section || !Number.isInteger(pIdx) || !substituteFaculty) continue;

            const subKey = substitutionKey(subDate, section, dayName, pIdx);
            const substitution = {
                id: substitutions[subKey]?.id || undefined,
                date: subDate,
                section,
                day: dayName,
                pIdx,
                originalFaculty: staff.name,
                substituteFaculty,
                reason,
                assignedBy: localStorage.getItem('sece_logged_in_user') || currentUserRole,
                assignedAt: new Date().toISOString()
            };
            const savedSub = await saveSubstitutionToBackend(substitution);
            substitutions[subKey] = { ...substitution, id: savedSub.id };
            savedSubs.push(substitutions[subKey]);

            const existingCov = coverageRequests[subKey] || {
                date: subDate,
                section,
                day: dayName,
                pIdx,
                subject,
                venue,
                absentStaff: staff.name,
                createdAt: new Date().toISOString()
            };
            existingCov.status = 'ACCEPTED';
            existingCov.requestedBy = substituteFaculty;
            existingCov.reason = reason;
            existingCov.decidedAt = new Date().toISOString();
            const savedCov = await saveCoverageRequestToBackend(existingCov);
            coverageRequests[subKey] = { ...existingCov, id: savedCov.id };

            await savePeriodNotificationToAPI({
                date: subDate,
                day: dayName,
                period: pIdx + 1,
                section,
                originalFaculty: staff.name,
                staff: substituteFaculty,
                subject: subject || 'Substitution arranged',
                reason,
                source: 'substitution'
            }).catch(() => {});

            await notifyClassStudentsViaEmail('SUBSTITUTION', {
                sectionName: section,
                date: subDate,
                day: dayName,
                periodNumber: pIdx + 1,
                subject: subject || 'Scheduled Class',
                venue,
                originalFaculty: staff.name,
                substituteFaculty,
                reason
            }).catch(() => {});
        }

        // For any scheduled period without a chosen substitute on the leave date(s), mark OPEN coverage request + student notice
        for (const dateStr of savedDateSet) {
            const dayName = _weekdayNameFromDateStr(dateStr);
            const periods = findPeriodsForStaffOnDay(staff.name, dayName);
            for (const p of periods) {
                const key = substitutionKey(dateStr, p.section, dayName, p.pIdx);
                if (substitutions[key]) continue;
                const req = coverageRequests[key] || {
                    date: dateStr,
                    section: p.section,
                    day: dayName,
                    pIdx: p.pIdx,
                    subject: p.subject,
                    venue: p.venue,
                    absentStaff: staff.name,
                    status: 'OPEN',
                    requestedBy: null,
                    createdAt: new Date().toISOString()
                };
                req.reason = reason;
                const savedReq = await saveCoverageRequestToBackend(req);
                coverageRequests[key] = { ...req, id: savedReq.id };
            }
        }

        saveSubstitutions();
        saveCoverageRequests();
        window._coverageHistoryCache = null;

        renderStaffAvailability();
        populateSubstituteFacultyOptions();
        renderCoverageRequests();
        renderTodaysSubstitutions();
        renderTimetableGrid();
        updateLeaveButtonState();
        window.renderMyUpcomingLeavesList?.();
        window.renderLeaveDatePeriodsPreview?.();
        window.updateAnnouncementTicker?.();
        window.refreshCoverageHistoryIfOpen?.();

        const rangeText = fromDate === toDate ? fromDate : `${fromDate} to ${toDate}`;
        showToast(
            savedSubs.length > 0 ? 'Leave & Substitutions Saved' : 'Leave Form Saved',
            savedSubs.length > 0
                ? `Saved ${savedLeaves.length} leave day(s) (${rangeText}) and ${savedSubs.length} substitution(s). Opening form & updating Coverage History.`
                : `Saved ${savedLeaves.length} leave day(s) (${rangeText}) with reason "${reason}". Generating Leave Form.`
        );

        if (currentUserRole === 'FACULTY' && typeof window.openFacultyLeaveSubFormModal === 'function') {
            setTimeout(() => {
                window.openFacultyLeaveSubFormModal({
                    autoGenerated: true,
                    focusDate: fromDate,
                    toDate,
                    scope: fromDate === toDate ? 'DATE' : 'RANGE'
                });
            }, 250);
        }
    } catch (error) {
        console.error('Unable to submit planned leave:', error);
        showToast('Leave Submission Failed', error.message || 'Could not save planned leave.');
    }
};

async function requestToCover(key) {
    if (!canManageSubstitutions()) {
        alert('Only Faculty and Admin can request to cover a period.');
        return;
    }
    const myName = getMyStaffIdentity();
    if (!myName) {
        alert('Please select which staff member you are first, at the top of this tab.');
        return;
    }
    const req = coverageRequests[key];
    if (!req) return;
    if (isMatchingFaculty(req.absentStaff, { name: myName, displayName: myName })) {
        alert('You cannot request to cover your own period.');
        return;
    }
    if (req.status !== 'OPEN') {
        alert('This period is no longer open for requests.');
        return;
    }
    req.status = 'REQUESTED';
    req.requestedBy = myName;
    req.requestedAt = new Date().toISOString();
    try {
        const saved = await saveCoverageRequestToBackend(req);
        req.id = saved.id;
    } catch (error) {
        req.status = 'OPEN';
        req.requestedBy = null;
        req.requestedAt = null;
        showToast('Request Not Sent', error.message || 'Could not save your coverage request.');
        return;
    }
    saveCoverageRequests();
    renderCoverageRequests();
    window.updateAnnouncementTicker?.();
    showToast('Request Sent', `Your request to cover ${req.subject} (Period ${req.pIdx + 1}, ${req.section}) was sent to ${req.absentStaff}. Waiting for their confirmation.`);
}

async function respondToCoverageRequest(key, accept) {
        const req = coverageRequests[key];
        if (!req) return;
        const myName = getMyStaffIdentity();
        const isAdmin = currentUserRole === 'ADMIN';
        if (!isAdmin && myName !== req.absentStaff) {
            alert('Only the absent staff member (or Admin) can accept or decline this request.');
            return;
        }

        try {
            if (accept) {
                req.status = 'ACCEPTED';
                req.decidedAt = new Date().toISOString();

                const subKey = substitutionKey(req.date, req.section, req.day, req.pIdx);
                const substitution = {
                    date: req.date,
                    section: req.section,
                    day: req.day,
                    pIdx: req.pIdx,
                    originalFaculty: req.absentStaff,
                    substituteFaculty: req.requestedBy,
                    reason: req.reason,
                    assignedBy: localStorage.getItem('sece_logged_in_user') || currentUserRole,
                    assignedAt: new Date().toISOString()
                };
                const savedSubstitution = await saveSubstitutionToBackend(substitution);
                substitutions[subKey] = { ...substitution, id: savedSubstitution.id };

                const savedRequest = await saveCoverageRequestToBackend(req);
                req.id = savedRequest.id;

                const notif = {
                    date: req.date,
                    day: req.day,
                    period: req.pIdx + 1,
                    section: req.section,
                    originalFaculty: req.absentStaff,
                    staff: req.requestedBy,
                    subject: req.subject || 'Substitution accepted',
                    reason: req.reason || 'Substitution accepted',
                    source: 'substitution'
                };
                await savePeriodNotificationToAPI(notif);
                const mailRes = await notifyClassStudentsViaEmail('SUBSTITUTION', {
                    sectionName: req.section,
                    date: req.date,
                    day: req.day,
                    periodNumber: req.pIdx + 1,
                    subject: req.subject || 'Scheduled Class',
                    venue: req.venue || '',
                    originalFaculty: req.absentStaff,
                    substituteFaculty: req.requestedBy,
                    reason: req.reason || 'Substitution accepted'
                });
                saveSubstitutions();
                showToast(
                    'Coverage Accepted',
                    `${req.requestedBy} will cover ${req.subject} (Period ${req.pIdx + 1}, ${req.section}) today.` +
                        (mailRes?.totalRecipients ? ` Emailed ${mailRes.totalRecipients} verified student(s).` : ' In-app notice posted for the class.')
                );
            } else {
                req.status = 'OPEN';
                req.requestedBy = null;
                req.declinedAt = new Date().toISOString();
                const savedRequest = await saveCoverageRequestToBackend(req);
                req.id = savedRequest.id;
                showToast('Coverage Declined', 'Request declined. The period is open for other staff to request again.');
            }
        } catch (error) {
            console.error('Unable to update coverage request:', error);
            showToast('Coverage Update Failed', error.message || 'Could not update the coverage request.');
            return;
        }
        saveCoverageRequests();
        renderCoverageRequests();
        renderTimetableGrid();
        renderTodaysSubstitutions();
        renderAdminLeaveNotifications();
        window.updateAnnouncementTicker?.();
        window.refreshCoverageHistoryIfOpen?.();

        if (accept && currentUserRole === 'FACULTY' && typeof window.openFacultyLeaveSubFormModal === 'function') {
            setTimeout(() => {
                window.openFacultyLeaveSubFormModal({ autoGenerated: true, focusDate: req.date });
            }, 350);
        }
    }

    function renderCoverageRequests() {
        const list = document.getElementById('coverageRequestsList');
        if (!list) return;
        const dateStr = todayDateStr();
        const myName = getMyStaffIdentity();
        const todays = Object.entries(coverageRequests).filter(([key, r]) => r.date === dateStr);

        if (todays.length === 0) {
            list.innerHTML = '<li class="list-group-item bg-dark text-muted small">No leave or coverage activity today.</li>';
            return;
        }

        list.innerHTML = todays.map(([key, r]) => {
            const isMyLeave = isMatchingFaculty(r.absentStaff, { name: myName, displayName: myName });
            const isAdmin = currentUserRole === 'ADMIN';
            const substitution = substitutions[key];
            const coveredBy = substitution?.substituteFaculty || (r.status === 'ACCEPTED' ? r.requestedBy : '');
            const isCovered = Boolean(substitution || r.status === 'ACCEPTED');
            let actions = '';
            if (r.status === 'OPEN' && !isMyLeave && !isCovered) {
                actions = `<button class="btn btn-sm btn-outline-success py-0" onclick="requestToCover('${key}')">Request to Cover</button>`;
            } else if (r.status === 'REQUESTED' && !isCovered && (isMyLeave || isAdmin)) {
                actions = `<button class="btn btn-sm btn-success py-0 me-1" onclick="respondToCoverageRequest('${key}', true)">Accept</button>
                       <button class="btn btn-sm btn-outline-danger py-0" onclick="respondToCoverageRequest('${key}', false)">Decline</button>`;
            }
            // Show Cancel Leave inline for the absent faculty's own OPEN entries
            const cancelBtn = (isMyLeave && r.status === 'OPEN')
                ? `<button class="btn btn-sm btn-warning py-0 mt-1" onclick="window.cancelMyLeave()">
                   <i class="fa-solid fa-rotate-left me-1"></i>Cancel Leave
               </button>`
                : '';
            const statusBadge = {
                OPEN: '<span class="badge bg-warning text-dark">Open</span>',
                REQUESTED: `<span class="badge bg-info text-dark">Requested by ${r.requestedBy}</span>`,
                ACCEPTED: `<span class="badge bg-success">Covered by ${r.requestedBy}</span>`
            }[r.status] || '';
            const coverageStatusBadge = isCovered
                ? `<span class="badge bg-success">${coveredBy ? `Covered by ${coveredBy}` : 'Covered'}</span>`
                : statusBadge;
            const leavePeriodMessage = isCovered
                ? `<strong>${r.absentStaff}</strong> is on leave &mdash; Period ${r.pIdx + 1} ${coveredBy ? `is covered by <strong>${coveredBy}</strong>` : 'is covered'}`
                : `<strong>${r.absentStaff}</strong> is on leave &mdash; Period ${r.pIdx + 1}`;
            const rowHighlight = isMyLeave ? 'border-start border-3 border-warning' : '';
            return `<li class="list-group-item bg-dark text-white small ${rowHighlight}">
            <div class="d-flex justify-content-between align-items-start flex-wrap gap-2">
                <div>
                    ${isMyLeave ? '<span class="badge bg-warning text-dark me-1">You</span>' : ''}
                    ${leavePeriodMessage} (${r.subject}), ${r.section}, ${r.venue}.
                    ${r.reason ? '<br><span class="text-muted">Reason: ' + r.reason + '</span>' : ''}
                </div>
                <div class="text-end">${coverageStatusBadge}<br>${actions}${cancelBtn}</div>
            </div>
        </li>`;
        }).join('');
    }

    // Real-time updates across browser tabs of the same origin: the 'storage' event
    // fires automatically in every OTHER open tab whenever localStorage changes here.
    window.addEventListener('storage', (e) => {
        if (!currentUserRole) return;

        if (e.key === COVERAGE_REQUESTS_KEY) {
            const oldData = coverageRequests;
            const newData = loadCoverageRequests();
            const myName = getMyStaffIdentity();

            Object.keys(newData).forEach(key => {
                const oldReq = oldData[key];
                const newReq = newData[key];
                if (!oldReq && newReq && newReq.status === 'OPEN') {
                    showToast('Staff Leave Alert', `${newReq.absentStaff} is on leave today - Period ${newReq.pIdx + 1} (${newReq.subject}), ${newReq.section} needs coverage.`);
                } else if (oldReq && newReq && oldReq.status !== newReq.status) {
                    if (newReq.status === 'REQUESTED' && newReq.absentStaff === myName) {
                        showToast('Coverage Request Received', `${newReq.requestedBy} wants to cover your Period ${newReq.pIdx + 1} (${newReq.subject}) today. Please accept or decline.`);
                    } else if (newReq.status === 'ACCEPTED' && newReq.requestedBy === myName) {
                        showToast('Request Accepted!', `You're confirmed to cover Period ${newReq.pIdx + 1} (${newReq.subject}), ${newReq.section} today.`);
                    } else if (newReq.status === 'OPEN' && oldReq.status === 'REQUESTED' && oldReq.requestedBy === myName) {
                        showToast('Request Declined', `Your request to cover Period ${newReq.pIdx + 1} was declined.`);
                    }
                }
            });

            coverageRequests = newData;
            renderCoverageRequests();
        }

        if (e.key === STAFF_STORAGE_KEY) {
            staffDirectory = loadStaffDirectory();
            renderStaffAvailability();
            populateSubstituteFacultyOptions();
            populateStaffIdentityDropdown();
        }

        if (e.key === SUBSTITUTION_STORAGE_KEY) {
            substitutions = loadSubstitutions();
            renderTimetableGrid();
            renderTodaysSubstitutions();
        }
    });

async function initSubstitutionModal() {
    const role = getEffectiveRole();
    if (['ADMIN', 'FACULTY', 'STUDENT'].includes(role)) currentUserRole = role;
    const loadErrors = [];
    const load = async (label, action) => {
        try {
            await action();
        } catch (error) {
            console.error(`Unable to load ${label}:`, error);
            loadErrors.push(`${label}: ${error.message || 'request failed'}`);
        }
    };

    await load('timetable', async () => {
        if (typeof window.loadTimetableData === 'function') await window.loadTimetableData();
    });
    await load('staff directory', syncStaffDirectoryFromBackend);
    if (role === 'FACULTY') {
        await load('faculty profile', syncFacultyProfileFromBackend);
        await load('faculty periods', syncFacultyAssignedPeriodsFromBackend);
    }
    await load('substitution records', syncSubstitutionsFromBackend);
    await load('leave and coverage records', async () => {
        if (role === 'STUDENT') {
            await syncFacultyLeavesFromBackend();
        } else {
            await Promise.all([syncCoverageRequestsFromBackend(), syncFacultyLeavesFromBackend()]);
        }
    });

    renderStaffAvailability();
    populateStaffIdentityDropdown();
    populateSubstituteFacultyOptions();
    populateSubPeriodOptions();
    renderTodaysSubstitutions();
    renderCoverageRequests();
    updateLeaveButtonState();

    const today = todayDateStr();
    const fromEl = document.getElementById('leaveFromDateInput');
    const toEl = document.getElementById('leaveToDateInput');
    if (fromEl && !fromEl.value) fromEl.value = today;
    if (toEl && !toEl.value) toEl.value = fromEl?.value || today;
    window.onLeaveDateRangeChange?.('init');
    window.renderMyUpcomingLeavesList?.();

    if (loadErrors.length) {
        showToast('Some Availability Data Did Not Load', loadErrors.join(' | '));
    }
}

        async function renderAdminLeaveNotifications() {
            const list = document.getElementById('adminAbsentNotifList');
            if (!list) return;

            list.innerHTML = '<div class="text-muted small">Refreshing leave and substitution status...</div>';
            try {
                await Promise.all([
                    syncSubstitutionsFromBackend(),
                    syncCoverageRequestsFromBackend(),
                    fetchPeriodNotificationsFromAPI()
                ]);
            } catch (error) {
                console.error('Unable to refresh leave and substitution notifications:', error);
                const errorMessage = document.createElement('div');
                errorMessage.className = 'alert alert-danger small mb-0';
                errorMessage.textContent = `Could not refresh leave and substitution notifications: ${error.message || 'request failed'}`;
                list.replaceChildren(errorMessage);
                return;
            }

            const dateStr = todayDateStr();
            const todaysLeaves = {};

            // 1. Load from coverageRequests
            if (typeof coverageRequests !== 'undefined') {
                Object.values(coverageRequests).forEach(req => {
                    if (req.date === dateStr && req.absentStaff) {
                        if (!todaysLeaves[req.absentStaff]) todaysLeaves[req.absentStaff] = [];
                        todaysLeaves[req.absentStaff].push({
                            pIdx: req.pIdx,
                            section: req.section,
                            status: req.status,
                            requestedBy: req.requestedBy
                        });
                    }
                });
            }

            // 2. Load explicit leave notifications as a fallback
            if (typeof loadPeriodNotifications === 'function') {
                const notifs = loadPeriodNotifications().filter(n => n.date === dateStr);
                notifs.forEach(n => {
                    if (n.source !== 'leave') return;
                    const pIdxVal = parseInt(n.period) - 1;
                    const periodDay = n.day || getTodayDayName();
                    const matchingSubstitution = n.section && periodDay
                        ? substitutions[substitutionKey(n.date, n.section, periodDay, pIdxVal)]
                        : null;
                    const substituteFaculty = matchingSubstitution?.substituteFaculty
                        || (n.staff && n.staff.trim().toLowerCase() !== 'coverage pending' ? n.staff : '');
                    // Even if originalFaculty is missing (e.g. manual entry without absent staff), we want to show it.
                    let fac = n.originalFaculty;
                    if (!fac || fac.trim() === '') {
                        const sec = n.section || (typeof currentSection !== 'undefined' ? currentSection : 'II CSE C');
                        if (sec && periodDay && timetableData[sec] && timetableData[sec][periodDay] && timetableData[sec][periodDay][pIdxVal]) {
                            fac = timetableData[sec][periodDay][pIdxVal].faculty;
                        }
                        if (!fac || fac.trim() === '' || fac === '-') {
                            fac = 'Unknown/Vacant Faculty';
                        }
                    }
                    if (!todaysLeaves[fac]) todaysLeaves[fac] = [];
                    const exists = todaysLeaves[fac].find(r => parseInt(r.pIdx) === pIdxVal && (r.section === n.section || !n.section));
                    if (!exists) {
                        todaysLeaves[fac].push({
                            pIdx: pIdxVal,
                            section: n.section || 'All',
                            status: substituteFaculty ? 'ACCEPTED' : 'OPEN',
                            requestedBy: substituteFaculty || null
                        });
                    } else if (substituteFaculty) {
                        exists.status = 'ACCEPTED';
                        exists.requestedBy = substituteFaculty;
                    }
                });
            }

            const adminChangeNotifs = (typeof getFacultyAdminTtNotifications === 'function')
                ? getFacultyAdminTtNotifications()
                : [];

            let adminChangeHtml = '';
            if (currentUserRole === 'FACULTY' && adminChangeNotifs.length > 0) {
                adminChangeHtml = `<div class="mb-3">
            <h6 class="text-warning fw-bold mb-2"><i class="fa-solid fa-calendar-check me-2"></i>Timetable Changes by Admin</h6>
            <ul class="list-group list-group-flush mb-2">
                ${adminChangeNotifs.map(n => `
                    <li class="list-group-item bg-dark text-white border-warning d-flex justify-content-between align-items-start gap-2">
                        <div>
                            <span class="badge bg-warning text-dark me-2">${n.day || 'Schedule'}</span>
                            <small class="text-muted">${n.date || ''}</small>
                            <div class="small mt-1">${n.reason || n.section || 'Your timetable was updated by Admin.'}</div>
                        </div>
                        <button type="button" class="btn btn-sm btn-outline-light py-0 px-2" onclick="window.dismissFacultyAdminTtNotif?.('${n._id || ''}')" title="Dismiss">
                            <i class="fa-solid fa-check"></i>
                        </button>
                    </li>
                `).join('')}
            </ul>
        </div>`;
            }

            const staffNames = Object.keys(todaysLeaves);
            if (staffNames.length === 0) {
                list.innerHTML = adminChangeHtml + '<div class="alert alert-success small py-2 mb-0"><i class="fa-solid fa-check-circle me-1"></i> No faculty members are on leave today.</div>';
                return;
            }

            let html = adminChangeHtml + '<ul class="list-group list-group-flush">';
            staffNames.forEach(staff => {
                // deduplicate identical periods for the same staff
                const uniquePeriods = [];
                todaysLeaves[staff].forEach(r => {
                    if (!uniquePeriods.find(x => x.pIdx === r.pIdx && x.section === r.section)) {
                        uniquePeriods.push(r);
                    }
                });

                const periodsDetails = uniquePeriods.sort((a, b) => parseInt(a.pIdx) - parseInt(b.pIdx)).map(r => {
                    let detail = `Period ${parseInt(r.pIdx) + 1} (${r.section})`;
                    if (r.status === 'ACCEPTED' && r.requestedBy) {
                        detail += ` - <span class="text-success fw-bold">Substituted by ${r.requestedBy}</span>`;
                    } else if (r.status === 'REQUESTED' && r.requestedBy) {
                        detail += ` - <span class="text-warning">Requested by ${r.requestedBy}</span>`;
                    } else {
                        detail += ` - <span class="text-danger">Pending Substitution</span>`;
                    }
                    return detail;
                }).join('<br>');

                html += `<li class="list-group-item bg-dark text-white border-secondary">
            <strong class="text-danger"><i class="fa-solid fa-user-xmark me-2"></i> ${staff} is on leave</strong><br>
            <div class="mt-2 small">${periodsDetails}</div>
        </li>`;
            });
            html += '</ul>';
            list.innerHTML = html;
        }

        function renderTimetableGrid() {
            const tbody = document.getElementById('ttGridBody');
            if (!tbody) return;
            tbody.innerHTML = '';

            const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

            // --- Custom Manual Override for Student Timetable ---
            let secString = typeof currentSection !== 'undefined' ? currentSection.replace(/_/g, ' ') : '';
            if (!secString) {
                let thText = document.getElementById('ttTitleHeader')?.innerText || '';
                let match = thText.match(/\(([^)]+)\)/);
                if (match) secString = match[1].split('-')[0].trim();
            }

            const roleForGrid = typeof getEffectiveRole === 'function' ? getEffectiveRole() : currentUserRole;
            if (secString && roleForGrid !== 'STUDENT') {
                try {
                    const manualData = JSON.parse(localStorage.getItem('class_tt_' + secString));
                    const manualCols = JSON.parse(localStorage.getItem('mc_tt_cols_' + secString));
                    if (manualData && manualCols) {
                        // We have a manual override grid! Let's render it directly and return.

                        // Update headers if any
                        const thead = tbody.parentElement.querySelector('thead tr');
                        if (thead && manualCols.length > 0) {
                            let thHtml = '<th style="width: 100px">Day Order</th>';
                            manualCols.forEach(col => {
                                const val = manualData._headers ? manualData._headers[col.key] || col.defTime : col.defTime;
                                if (col.isBreak && col.key !== 'ACT') {
                                    thHtml += `<th class="text-warning text-center" style="width: 35px; line-height: 1.2; padding: 0.25rem">${val.replace(' - ', '<br/>-<br/>')}</th>`;
                                } else {
                                    thHtml += `<th>${col.label}<br /><small class="text-dim">${val}</small></th>`;
                                }
                            });
                            thead.innerHTML = thHtml;
                        }

                        let html = '';
                        days.forEach(day => {
                            html += `<tr><td class="fw-bold">${day}</td>`;
                            const dayData = manualData[day] || {};
                            manualCols.forEach(col => {
                                if (col.isBreak && col.key !== 'ACT') {
                                    html += `<td class="text-warning small align-middle vertical-text" style="writing-mode: vertical-rl; transform: rotate(180deg); letter-spacing: 2px;">${col.label.toUpperCase()}</td>`;
                                } else {
                                    const val = dayData[col.key] || 'FREE';
                                    let cssClass = 'text-dim';
                                    if (val !== 'FREE') {
                                        if (val.includes('Lab') || val.includes('LAB')) cssClass = 'text-info';
                                        else cssClass = 'text-success';
                                    }
                                    html += `<td>
                                <div class="fw-bold ${cssClass}">${val}</div>
                            </td>`;
                                }
                            });
                            html += `</tr>`;
                        });
                        tbody.innerHTML = html;
                        return; // SKIP the rest of the function!
                    }
                } catch (e) {
                    console.error(e);
                }
            }
            // --- End Custom Manual Override ---

            let data = null;
            if (window.currentTimetableEntries && window.currentTimetableEntries.length > 0) {
                let filteredEntries = window.currentTimetableEntries;
                if (typeof currentSection !== 'undefined' && currentSection) {
                    let q1 = currentSection.toUpperCase();
                    let q2 = currentSection.replace('_', ' ').toUpperCase();
                    filteredEntries = filteredEntries.filter(e => {
                        if (!e.sectionName) return false;
                        let sName = e.sectionName.toUpperCase();
                        return sName === q1 || sName === q2 || sName.includes(q1) || sName.includes(q2);
                    });
                }
                if (filteredEntries.length > 0) {
                    data = {};
                    days.forEach(day => {
                        data[day] = Array(8).fill({ sub: 'FREE', code: '-', faculty: '-', venue: '-', cat: 'cat-theory' });
                    });
                    filteredEntries.forEach(entry => {
                        let day = entry.day;
                        let pIdx = (entry.slotNumber || 1) - 1;
                        if (pIdx >= 0 && pIdx < 8 && data[day]) {
                            const sName = entry.subjectName || entry.subjectCode || 'FREE';
                            const low = sName.toLowerCase();
                            let cat = (entry.subjectType === 'LAB' || entry.subjectType === 'PROJECT' || low.includes('lab') || low.includes('practical') || low.includes('project')) ? 'cat-lab' : (low === 'alt' ? 'cat-alt' : 'cat-theory');
                            data[day][pIdx] = {
                                sub: sName,
                                code: entry.subjectCode || '',
                                faculty: entry.teacherName || '-',
                                venue: entry.roomNumber || entry.labName || 'TBA',
                                cat: cat
                            };
                        }
                    });
                }
            }
            if (!data) {
                if (roleForGrid === 'STUDENT' && window.currentTimetableEntriesLoaded) {
                    // Authoritative DB returned no entries for this student's current semester — do not show old-semester or other-class cached timetables
                    const semBadge = window.currentStudentSemester ? `Semester ${window.currentStudentSemester}` : 'your current semester';
                    const warnTr = document.createElement('tr');
                    warnTr.innerHTML = `<td colspan="10" class="text-center py-3 bg-dark border border-warning text-warning small fw-semibold"><i class="fa-solid fa-clock me-2"></i>No timetable has been assigned yet for <strong>${semBadge}</strong>. Your previous semester timetable is hidden until Admin assigns your new semester timetable.</td>`;
                    tbody.appendChild(warnTr);
                    data = {};
                    days.forEach(day => {
                        data[day] = Array(7).fill({ sub: 'FREE', code: '-', faculty: '-', venue: '-', cat: 'cat-theory' });
                    });
                } else {
                    timetableData = loadSavedTimetable();
                    data = timetableData[currentSection];
                    if (!data) {
                        data = {};
                        days.forEach(day => {
                            data[day] = Array(7).fill({ sub: 'FREE', code: '-', faculty: '-', venue: '-', cat: 'cat-theory' });
                        });
                    }
                }
            }

            days.forEach(day => {
                const tr = document.createElement('tr');

                // Day header cell
                const dayTd = document.createElement('td');
                dayTd.className = 'fw-bold bg-dark text-info text-center align-middle';
                dayTd.style.fontSize = '0.8rem';
                dayTd.innerHTML = `${day}`;
                tr.appendChild(dayTd);

                let periods = data[day] || Array(7).fill({ sub: 'FREE', code: '-', faculty: '-', venue: '-', cat: 'cat-theory' });
                if (typeof window.applyEffectiveOverridesToGridDay === 'function') {
                    periods = window.applyEffectiveOverridesToGridDay(day, periods);
                }

                // Period 1
                tr.appendChild(createCell(day, 0, periods[0]));
                // Period 2
                tr.appendChild(createCell(day, 1, periods[1]));

                // Tea Break Cell
                if (day === 'Monday') {
                    const teaTd = document.createElement('td');
                    teaTd.className = 'tt-break-cell align-middle';
                    teaTd.rowSpan = 6;
                    teaTd.innerHTML = 'T<br/>E<br/>A<br/><br/>B<br/>R<br/>E<br/>A<br/>K<br/><div style="font-size:0.55rem; line-height: 1.1; margin-top: 10px;">10.40<br/>-<br/>11.00</div>';
                    tr.appendChild(teaTd);
                }

                // Period 3
                tr.appendChild(createCell(day, 2, periods[2]));
                // Period 4
                tr.appendChild(createCell(day, 3, periods[3]));

                // Lunch Break Cell
                if (day === 'Monday') {
                    const lunchTd = document.createElement('td');
                    lunchTd.className = 'tt-break-cell align-middle';
                    lunchTd.rowSpan = 6;
                    lunchTd.innerHTML = 'L<br/>U<br/>N<br/>C<br/>H<br/><br/>B<br/>R<br/>E<br/>A<br/>K<br/><div style="font-size:0.55rem; line-height: 1.1; margin-top: 10px;">01.00<br/>-<br/>01.40</div>';
                    tr.appendChild(lunchTd);
                }

                // Period 5
                tr.appendChild(createCell(day, 4, periods[4]));

                // Activity Hour (renders slot 8 / ACT if assigned, otherwise placeholder)
                const actData = periods[7] || { sub: 'FREE', code: '-', faculty: '-', venue: '-', cat: 'cat-theory' };
                if (actData.sub && actData.sub !== 'FREE' && actData.sub !== '-') {
                    tr.appendChild(createCell(day, 7, actData));
                } else {
                    const actTd = document.createElement('td');
                    const isEditable = (currentUserRole === 'ADMIN' || currentUserRole === 'FACULTY');
                    actTd.className = `align-middle cat-theory${isEditable ? ' editable-cell' : ''}`;
                    actTd.innerHTML = '<div class="text-secondary" style="font-size:0.7rem">-</div>';
                    if (isEditable) actTd.onclick = () => openEditPeriodModal(day, 7, actData);
                    tr.appendChild(actTd);
                }

                // Period 6
                tr.appendChild(createCell(day, 5, periods[5]));
                // Period 7
                tr.appendChild(createCell(day, 6, periods[6]));

                tbody.appendChild(tr);
            });

            if (typeof window.updateStudentDashboardPeriod === 'function') window.updateStudentDashboardPeriod();
        }

        // Student Dashboard Ongoing Period Logic
        if (window.__studentDashboardPeriodInterval) {
            clearInterval(window.__studentDashboardPeriodInterval);
            window.__studentDashboardPeriodInterval = null;
        }


        // Backend Timetable Loader (populates Student / Faculty / Admin grids from database)
        window.loadTimetableData = async function () {
            try {
                const token = localStorage.getItem('jwt_token');
                if (!token) return [];
                const res = await apiFetch('/api/timetable');
                if (!res || !res.ok) return [];
                const entries = await res.json();
                window.currentTimetableEntries = Array.isArray(entries) ? entries : [];
                window.currentTimetableEntriesLoaded = true;

                if (typeof getEffectiveRole === 'function' && getEffectiveRole() === 'STUDENT') {
                    if (window.currentTimetableEntries.length > 0) {
                        const firstSec = window.currentTimetableEntries[0].sectionName;
                        if (firstSec) {
                            currentSection = firstSec;
                            window.currentSection = firstSec;
                            localStorage.setItem('sece_last_viewed_section', firstSec);
                            window.updateBannerHeaders?.(firstSec);
                            const ttTitleHeader = document.getElementById('ttTitleHeader');
                            if (ttTitleHeader) ttTitleHeader.innerText = firstSec;
                        }
                    }
                }
                if (typeof window.refreshStudentEffectiveTempUpdates === 'function') {
                    window.refreshStudentEffectiveTempUpdates().then(() => {
                        if (typeof renderTimetableGrid === 'function') renderTimetableGrid();
                    });
                }
                return window.currentTimetableEntries;
            } catch (err) {
                console.warn('Could not load backend timetable entries:', err);
                return [];
            }
        };

        // Helper to Create Period Cell
        function createCell(day, pIdx, pData) {
            const td = document.createElement('td');
            const isEditable = (currentUserRole === 'ADMIN' || currentUserRole === 'FACULTY');
            const sub = getSubstitutionFor(currentSection, day, pIdx);

            td.className = `${pData.cat || 'cat-theory'} ${isEditable ? 'editable-cell' : ''} ${sub ? 'substituted-cell' : ''} position-relative`;

            if (sub && currentUserRole !== 'STUDENT') {
                td.innerHTML = `
            <span class="slot-badge">${pData.sub}</span>
            <span class="slot-subtext">${sub.substituteFaculty}</span>
            <span class="slot-venue">${pData.venue}</span>
            <span class="substituted-badge">Substitute - Today Only</span>
            ${isEditable ? '<button class="btn btn-outline-warning btn-sm mt-2 py-0 px-2" style="font-size: 0.75rem; border-radius: 4px;" onclick="openEditPeriodModal(\'' + day + '\', ' + pIdx + ', ' + JSON.stringify(pData).replace(/"/g, '&quot;') + ')"><i class="fa-solid fa-pen-to-square me-1"></i>Edit</button>' : ''}
        `;
            } else {
                td.innerHTML = `
            <span class="slot-badge">${pData.sub}</span>
            <span class="slot-subtext">${pData.faculty}</span>
            <span class="slot-venue">${pData.venue}</span>
            ${typeof window.renderTempBadgeForCell === 'function' ? window.renderTempBadgeForCell(pData) : ''}
            ${isEditable ? '<button class="btn btn-outline-warning btn-sm mt-2 py-0 px-2" style="font-size: 0.75rem; border-radius: 4px;" onclick="openEditPeriodModal(\'' + day + '\', ' + pIdx + ', ' + JSON.stringify(pData).replace(/"/g, '&quot;') + ')"><i class="fa-solid fa-pen-to-square me-1"></i>Edit</button>' : ''}
        `;
            }

            if (isEditable) {
                // Editing still targets the original recurring slot, not today's one-off substitute
                td.onclick = () => openEditPeriodModal(day, pIdx, pData);
            }

            return td;
        }

        // Admin-only: clear all saved timetable edits and go back to the original default schedule
        function resetTimetableEdits() {
            if (currentUserRole !== 'ADMIN') {
                alert('Only Admin can reset the timetable to defaults.');
                return;
            }
            if (!confirm('This will permanently discard all saved period edits (for every section) and restore the original default schedule. Continue?')) return;
            localStorage.removeItem(TIMETABLE_STORAGE_KEY);
            timetableData = loadSavedTimetable();
            renderTimetableGrid();
            showToast('Timetable Reset', 'All saved edits cleared. Showing the original default schedule.');
        }

        // Render Course Reference Table
        function renderCourseRefTable() {
            const tbody = document.getElementById('courseRefBody');
            if (!tbody) return;
            tbody.innerHTML = '';

            // Derive live course rows from DB entries or saved grid for currentSection when available
            const dynamicMap = new Map();
            const secFilter = (typeof currentSection !== 'undefined' && currentSection) ? currentSection.replace('_', ' ').toUpperCase() : '';
            if (window.currentTimetableEntries && window.currentTimetableEntries.length > 0) {
                window.currentTimetableEntries.forEach(e => {
                    if (secFilter && e.sectionName && e.sectionName.toUpperCase() !== secFilter && !e.sectionName.toUpperCase().includes(secFilter)) return;
                    const sub = e.subjectName || e.subjectCode || '';
                    if (!sub || sub.toUpperCase() === 'FREE') return;
                    const fac = e.teacherName || '-';
                    const venue = e.roomNumber || e.labName || '-';
                    const cat = (e.subjectType === 'LAB' || sub.toLowerCase().includes('lab') || sub.toLowerCase().includes('practical')) ? 'PC (Lab)' : 'PC';
                    const key = `${sub.toLowerCase()}|${venue.toLowerCase()}`;
                    if (!dynamicMap.has(key)) {
                        dynamicMap.set(key, { short: sub, code: e.subjectCode && e.subjectCode !== sub ? `${e.subjectCode} ${sub}` : sub, faculty: fac, venue, cat, credits: '-', hrs: 1 });
                    } else {
                        dynamicMap.get(key).hrs += 1;
                    }
                });
            } else if (currentSection && timetableData[currentSection]) {
                Object.values(timetableData[currentSection]).forEach(dayList => {
                    if (!Array.isArray(dayList)) return;
                    dayList.forEach(c => {
                        if (!c || !c.sub || c.sub.toUpperCase() === 'FREE') return;
                        const key = `${c.sub.toLowerCase()}|${(c.venue || '').toLowerCase()}`;
                        if (!dynamicMap.has(key)) {
                            dynamicMap.set(key, { short: c.sub, code: c.code || c.sub, faculty: c.faculty || '-', venue: c.venue || '-', cat: c.cat === 'cat-lab' ? 'PC (Lab)' : 'PC', credits: '-', hrs: 1 });
                        } else {
                            dynamicMap.get(key).hrs += 1;
                        }
                    });
                });
            }

            const roleNow = typeof getEffectiveRole === 'function' ? getEffectiveRole() : currentUserRole;
            const rows = dynamicMap.size > 0
                ? Array.from(dynamicMap.values())
                : ((roleNow === 'STUDENT' && window.currentTimetableEntriesLoaded) ? [] : courseReferenceList);
            if (rows.length === 0) {
                tbody.innerHTML = '<tr><td colspan="7" class="text-center text-muted py-3">No courses assigned for this class yet.</td></tr>';
                return;
            }
            rows.forEach(item => {
                const tr = document.createElement('tr');
                if (String(item.short).toUpperCase() === 'ALT') tr.className = 'table-warning text-dark font-semibold';

                tr.innerHTML = `
            <td><strong class="text-info">${item.short}</strong></td>
            <td>${item.code}</td>
            <td>${item.faculty}</td>
            <td><span class="badge bg-secondary">${item.venue}</span></td>
            <td>${item.cat}</td>
            <td>${item.credits}</td>
            <td>${item.hrs}</td>
        `;
                tbody.appendChild(tr);
            });
        }

        // Role Switcher Handler
        function switchRole(role, silent = false) {
            if (!currentUserRole && !silent) return;
            if (!silent && role !== currentUserRole) {
                showToast('Access Denied', 'Please log out and sign in with the required account type.');
                return;
            }
            currentUserRole = role;
            document.body.classList.toggle('student-view', role === 'STUDENT');
            const crLabel = document.getElementById('currentRoleLabel'); if (crLabel) crLabel.innerText = `Role: ${role}`;

            const bannerText = document.getElementById('roleBannerText');
            if (bannerText) {
                if (role === 'ADMIN') {
                    bannerText.innerHTML = `Logged in as <strong>ADMIN</strong>. Full permission enabled: Edit periods and manage subjects/classes/venues.`;
                } else if (role === 'FACULTY') {
                    bannerText.innerHTML = `Logged in as <strong>FACULTY</strong>. You have period editing privileges and Class Advisor access where assigned.`;
                } else {
                    bannerText.innerHTML = `Logged in as <strong>STUDENT</strong>. View mode active. Your email and full contact numbers are hidden from student view.`;
                }
            }

            const classInfoBlock = document.getElementById('classInfoBlock');
            if (classInfoBlock) {
                if (role === 'STUDENT') {
                    classInfoBlock.classList.add('d-none');
                    classInfoBlock.classList.remove('d-flex');
                } else {
                    classInfoBlock.classList.remove('d-none');
                    classInfoBlock.classList.add('d-flex');
                }
            }

            const roleBanner = document.getElementById('roleBanner');
            if (roleBanner) {
                if (role === 'ADMIN' || role === 'STUDENT') {
                    roleBanner.classList.add('d-none');
                } else {
                    roleBanner.classList.remove('d-none');
                }
            }

            const roleBannerTextContainer = document.getElementById('roleBannerTextContainer');
            if (roleBannerTextContainer) {
                if (role === 'STUDENT') {
                    roleBannerTextContainer.classList.add('d-none');
                } else {
                    roleBannerTextContainer.classList.remove('d-none');
                }
            }

            const batchInfoCard = document.getElementById('batchInfoCard');
            const batchInfoCardBody = document.getElementById('batchInfoCardBody');
            if (batchInfoCard && batchInfoCardBody) {
                if (role === 'STUDENT') {
                    batchInfoCard.classList.remove('card', 'shadow', 'border-secondary', 'bg-dark');
                    batchInfoCardBody.classList.remove('card-body', 'p-3');
                    batchInfoCardBody.classList.add('d-flex', 'flex-row', 'gap-4', 'align-items-center');
                    batchInfoCardBody.style.fontSize = '1.1rem';
                    Array.from(batchInfoCardBody.children).forEach(child => {
                        child.classList.remove('justify-content-between', 'mb-2');
                        child.classList.add('gap-2');
                    });
                } else {
                    batchInfoCard.classList.add('card', 'shadow', 'border-secondary', 'bg-dark');
                    batchInfoCardBody.classList.add('card-body', 'p-3');
                    batchInfoCardBody.classList.remove('d-flex', 'flex-row', 'gap-4', 'align-items-center');
                    batchInfoCardBody.style.fontSize = '0.9rem';
                    Array.from(batchInfoCardBody.children).forEach((child, index) => {
                        child.classList.add('justify-content-between');
                        child.classList.remove('gap-2');
                        if (index < 2) child.classList.add('mb-2'); // Add mb-2 to first two
                    });
                }
            }

            // Role-specific visibility logic according to implementation plan

            // 1. Account Settings -> hide entirely
            const accBtn = document.getElementById('accountSettingsBtn');
            if (accBtn) accBtn.style.display = 'none';

            // 2. Student Profile (My Student Detail) -> visible only for STUDENT
            const profileBtn = document.getElementById('studentProfileBtn');
            if (profileBtn) {
                if (role === 'STUDENT') {
                    profileBtn.classList.remove('d-none');
                    profileBtn.classList.add('d-flex');
                } else {
                    profileBtn.classList.add('d-none');
                    profileBtn.classList.remove('d-flex');
                }
            }

            // Manage Sections -> Visible only to ADMIN
            const manageSectionsBtn = document.getElementById('manageSectionsBtn');
            if (manageSectionsBtn) {
                if (role === 'ADMIN') {
                    manageSectionsBtn.classList.remove('d-none');
                    manageSectionsBtn.classList.add('d-flex');
                } else {
                    manageSectionsBtn.classList.add('d-none');
                    manageSectionsBtn.classList.remove('d-flex');
                }
            }

            // Additional: Period Notifications (Visible to ALL roles now)
            const studentDayNotificationBtn = document.getElementById('studentDayNotificationBtn');
            if (studentDayNotificationBtn) {
                studentDayNotificationBtn.classList.remove('d-none');
                studentDayNotificationBtn.classList.add('d-flex');
            }

            // 3. Register Notifications Modal options
            const notifBellBtn = document.getElementById('notifBellBtn');
            if (notifBellBtn) {
                if (role === 'ADMIN') {
                    notifBellBtn.classList.add('d-none');
                    notifBellBtn.classList.remove('d-flex');
                } else {
                    notifBellBtn.classList.remove('d-none');
                    notifBellBtn.classList.add('d-flex');
                }
            }

            const deptFilterWrapper = document.getElementById('deptFilterWrapper');
            const secFilterWrapper = document.getElementById('secFilterWrapper');
            const ttPopupOverlayWrapper = document.getElementById('ttPopupOverlayWrapper');
            const adminControlPanelContainer = document.getElementById('adminControlPanelContainer');
            const referenceTableArea = document.getElementById('referenceTableArea');
            const studentFacultyAvailabilityArea = document.getElementById('studentFacultyAvailabilityArea');
            const adminTTPlaceholder = document.getElementById('adminTTPlaceholder');

            // Admin Control Panel
            if (adminControlPanelContainer) {
                if (role === 'ADMIN') {
                    adminControlPanelContainer.style.display = 'block';
                } else {
                    adminControlPanelContainer.style.display = 'none';
                }
            }

            // Timetable & Related Tables Visibility
            if (role === 'ADMIN') {
                if (ttPopupOverlayWrapper) ttPopupOverlayWrapper.classList.add('d-none');
                if (referenceTableArea) referenceTableArea.classList.add('d-none');
                if (studentFacultyAvailabilityArea) studentFacultyAvailabilityArea.classList.add('d-none');
                if (adminTTPlaceholder) adminTTPlaceholder.classList.add('d-none'); // Hide the placeholder too
            } else if (role === 'FACULTY') {
                if (ttPopupOverlayWrapper) ttPopupOverlayWrapper.classList.remove('d-none');
                if (referenceTableArea) referenceTableArea.classList.remove('d-none');
                if (studentFacultyAvailabilityArea) studentFacultyAvailabilityArea.classList.add('d-none');
                if (adminTTPlaceholder) adminTTPlaceholder.classList.add('d-none');
            } else { // STUDENT
                if (ttPopupOverlayWrapper) ttPopupOverlayWrapper.classList.remove('d-none');
                if (referenceTableArea) referenceTableArea.classList.remove('d-none');
                if (studentFacultyAvailabilityArea) studentFacultyAvailabilityArea.classList.remove('d-none');
                if (adminTTPlaceholder) adminTTPlaceholder.classList.add('d-none');
            }

            // Filters Visibility
            if (deptFilterWrapper && secFilterWrapper) {
                if (role === 'STUDENT') {
                    deptFilterWrapper.classList.add('d-none');
                    secFilterWrapper.classList.add('d-none');
                } else {
                    deptFilterWrapper.classList.remove('d-none');
                    secFilterWrapper.classList.remove('d-none');
                }
            }

            const facultyAdminNotificationsBtn = document.getElementById('facultyAdminNotificationsBtn');
            if (facultyAdminNotificationsBtn) {
                facultyAdminNotificationsBtn.style.setProperty('display', (role === 'ADMIN' || role === 'FACULTY') ? 'inline-flex' : 'none', 'important');
            }

            const studentEmailLabel = document.getElementById('studentEmailLabel');
            if (studentEmailLabel) {
                if (role === 'FACULTY') {
                    studentEmailLabel.innerHTML = '<i class="fa-solid fa-envelope text-info me-1"></i> Faculty college email id';
                } else {
                    studentEmailLabel.innerHTML = '<i class="fa-solid fa-envelope text-info me-1"></i> Student Email ID';
                }
            }

            // Hide all legacy 'Add New Student' buttons everywhere for ALL roles since we have the new dedicated button
            const addStudentBtns = document.querySelectorAll('button[onClick="window.openAddStudentFromDetails()"]');
            addStudentBtns.forEach(btn => btn.style.display = 'none');

            // Remove "Wednesday Placement ALT Class Reminder" for STUDENT, FACULTY
            const prefWed = document.getElementById('prefWedContainer');
            if (prefWed) prefWed.style.display = (role === 'STUDENT' || role === 'FACULTY') ? 'none' : 'block';

            // Remove "Timetable / Period Substitution SMS Alert" for FACULTY
            const prefTimetable = document.getElementById('prefTimetableContainer');
            if (prefTimetable) prefTimetable.style.display = (role === 'FACULTY') ? 'none' : 'block';

            // My Leave & Coverage Requests -> hide for ADMIN
            const myLeaveTabLi = document.getElementById('myLeaveTabLi');
            if (myLeaveTabLi) {
                if (role === 'ADMIN') {
                    myLeaveTabLi.classList.add('d-none');
                } else {
                    myLeaveTabLi.classList.remove('d-none');
                }
            }

            // Faculty Email Directory in Manage Sections -> remove for FACULTY
            const facEmailDir = document.getElementById('facultyEmailDirectory');
            if (facEmailDir) facEmailDir.style.display = role === 'FACULTY' ? 'none' : 'block';

            // New Feature: "Manage Students / Add Students"
            const manageStudentsBtn = document.getElementById('manageStudentsBtn');
            if (manageStudentsBtn) {
                if (role === 'ADMIN') {
                    manageStudentsBtn.classList.remove('d-none');
                    manageStudentsBtn.classList.add('d-flex');
                } else {
                    manageStudentsBtn.classList.add('d-none');
                    manageStudentsBtn.classList.remove('d-flex');
                }
            }

            // Removed old Enrolled Students Roster hiding logic since modals are now separated

            const manageFacultyBtn = document.getElementById('manageFacultyBtn');
            if (manageFacultyBtn) {
                if (role === 'ADMIN') {
                    manageFacultyBtn.classList.remove('d-none');
                    manageFacultyBtn.classList.add('d-flex');
                } else {
                    manageFacultyBtn.classList.add('d-none');
                    manageFacultyBtn.classList.remove('d-flex');
                }
            }

            // Manage Announcements -> visible for ADMIN and FACULTY, hidden for STUDENT
            const manageAnnouncementsBtn = document.getElementById('manageAnnouncementsBtn');
            if (manageAnnouncementsBtn) {
                if (role === 'ADMIN' || role === 'FACULTY') {
                    manageAnnouncementsBtn.classList.remove('d-none');
                    manageAnnouncementsBtn.classList.add('d-flex');
                } else {
                    manageAnnouncementsBtn.classList.add('d-none');
                    manageAnnouncementsBtn.classList.remove('d-flex');
                }
            }

            // Always refresh the ticker for all roles so students see current announcements
            if (typeof updateAnnouncementTicker === 'function') updateAnnouncementTicker();

            // Make Timetable Title Editable for Admin & Faculty
            const ttTitleHeader = document.getElementById('ttTitleHeader');
            const ttTitleEditIcon = document.getElementById('ttTitleEditIcon');
            if (ttTitleHeader && ttTitleEditIcon) {
                if (role === 'ADMIN' || role === 'FACULTY') {
                    ttTitleHeader.contentEditable = true;
                    ttTitleHeader.style.borderColor = 'var(--bs-secondary)';
                    ttTitleEditIcon.classList.remove('d-none');

                    ttTitleHeader.onblur = function () {
                        localStorage.setItem('sece_custom_tt_title_' + currentSection, this.innerText);
                        showToast('Title Saved', 'Custom timetable title saved successfully.');
                    };

                    ttTitleEditIcon.onclick = function () {
                        ttTitleHeader.focus();
                        // Select all text
                        const range = document.createRange();
                        range.selectNodeContents(ttTitleHeader);
                        const sel = window.getSelection();
                        sel.removeAllRanges();
                        sel.addRange(range);
                    };
                } else {
                    ttTitleHeader.contentEditable = false;
                    ttTitleHeader.style.borderColor = 'transparent';
                    ttTitleEditIcon.classList.add('d-none');
                }

                // Load custom title on startup
                const customTitle = localStorage.getItem('sece_custom_tt_title_' + currentSection);
                if (customTitle && role !== 'STUDENT') {
                    ttTitleHeader.innerText = customTitle;
                } else if (role === 'STUDENT') {
                    let studentSec = typeof currentSection !== 'undefined' ? currentSection : '';
                    const s = currentStudentRecord();
                    if (s && (s.sec || s.section)) {
                        studentSec = s.sec || (s.section.sectionName || s.section.name || s.section);
                    }
                    if (studentSec) {
                        ttTitleHeader.innerText = studentSec;
                    }
                }
            }

            // Setup edit icons to open modal
            const batchEditIcon = document.getElementById('batchEditIcon');
            const semEditIcon = document.getElementById('semEditIcon');
            const ayEditIcon = document.getElementById('ayEditIcon');

            const bannerBatchRow = document.getElementById('bannerBatchRow');
            const bannerSemRow = document.getElementById('bannerSemRow');

            if (role === 'FACULTY') {
                if (bannerBatchRow) bannerBatchRow.classList.add('d-none');
                if (bannerSemRow) bannerSemRow.classList.add('d-none');
            }

            if (role === 'ADMIN' || role === 'FACULTY') {
                if (batchEditIcon) batchEditIcon.classList.add('d-none');
                if (semEditIcon) semEditIcon.classList.add('d-none');
                if (ayEditIcon) {
                    ayEditIcon.classList.remove('d-none');
                    ayEditIcon.onclick = () => {
                        if (window.openEditAyModal) window.openEditAyModal();
                    };
                }
            } else {
                if (batchEditIcon) batchEditIcon.classList.add('d-none');
                if (semEditIcon) semEditIcon.classList.add('d-none');
                if (ayEditIcon) ayEditIcon.classList.add('d-none');
            }

            const targetSec = currentSection || "";
            window.updateBannerHeaders(targetSec);

            // Standard dashboard updates
            if (role === 'STUDENT') {
                if (typeof window.loadTimetableData === 'function') {
                    window.loadTimetableData().then(() => {
                        renderTimetableGrid();
                        renderCourseRefTable();
                        renderStudentsRoster();
                    });
                } else {
                    renderTimetableGrid();
                    renderStudentsRoster();
                }
                if (typeof window.fetchStudentDynamicDashboard === 'function') {
                    window.fetchStudentDynamicDashboard();
                    if (window.dynamicDashboardInterval) clearInterval(window.dynamicDashboardInterval);
                    window.dynamicDashboardInterval = setInterval(window.fetchStudentDynamicDashboard, 30000);
                }
                if (typeof window.loadStudentClassDocuments === 'function') {
                    window.loadStudentClassDocuments();
                }
                if (typeof window.refreshStudentQuizVisibility === 'function') {
                    window.refreshStudentQuizVisibility();
                }
            } else {
                if (typeof window.loadTimetableData === 'function') {
                    window.loadTimetableData().then(() => {
                        if (typeof onFilterChange === 'function') onFilterChange();
                        else { renderTimetableGrid(); renderCourseRefTable(); }
                    });
                }
                if (typeof onFilterChange === 'function') {
                    onFilterChange();
                } else {
                    renderTimetableGrid();
                    renderStudentsRoster();
                }
            }

            renderNotificationStatus();
            toggleSubstitutionUI();
            if (typeof window.refreshDownloadTtSetting === 'function') {
                window.refreshDownloadTtSetting();
            }
            const refreshLeaveAndSubstitutionState = async () => {
                try {
                    await Promise.all([
                        syncSubstitutionsFromBackend(),
                        syncFacultyLeavesFromBackend(),
                        role === 'STUDENT' ? Promise.resolve() : syncCoverageRequestsFromBackend(),
                        fetchPeriodNotificationsFromAPI(),
                        typeof window.refreshDownloadTtSetting === 'function' ? window.refreshDownloadTtSetting() : Promise.resolve()
                    ]);
                    renderTimetableGrid();
                    renderTodaysSubstitutions();
                    renderCoverageRequests();
                    renderStaffAvailability();
                    updateLeaveButtonState();
                    if (role === 'FACULTY' && typeof window.syncFacultyPersonalTtFromBackend === 'function') {
                        await window.syncFacultyPersonalTtFromBackend();
                        if (typeof window.renderFacultyPersonalTT === 'function') window.renderFacultyPersonalTT();
                    }
                    if (role === 'STUDENT' && typeof window.refreshStudentQuizVisibility === 'function') {
                        await window.refreshStudentQuizVisibility();
                    }
                    const notificationModal = document.getElementById('periodNotificationModal');
                    if (notificationModal && !notificationModal.classList.contains('d-none')) {
                        await renderPeriodNotifications();
                    }
                } catch (error) {
                    console.error('Unable to refresh leave and substitution updates:', error);
                    if (/Request failed \((401|403)\)/.test(error.message || '')) {
                        clearInterval(window._leaveSubstitutionRefreshTimer);
                        window._leaveSubstitutionRefreshTimer = null;
                        showToast('Session Access Error', 'Sign in again to receive leave and substitution updates.');
                    }
                }
            };
            if (window._leaveSubstitutionRefreshTimer) {
                clearInterval(window._leaveSubstitutionRefreshTimer);
            }
            refreshLeaveAndSubstitutionState();
            window._leaveSubstitutionRefreshTimer = setInterval(refreshLeaveAndSubstitutionState, 30000);
            if (typeof window.renderFacultyPersonalTT === 'function') window.renderFacultyPersonalTT();
            if (role === 'FACULTY') {
                if (typeof window.syncFacultyPersonalTtFromBackend === 'function') {
                    window.syncFacultyPersonalTtFromBackend().then(() => {
                        if (typeof window.renderFacultyPersonalTT === 'function') window.renderFacultyPersonalTT();
                    });
                }
                if (typeof fetchPeriodNotificationsFromAPI === 'function') {
                    fetchPeriodNotificationsFromAPI().then(() => {
                        if (typeof window.renderFacultyAdminTtBanner === 'function') window.renderFacultyAdminTtBanner();
                        if (typeof updateAnnouncementTicker === 'function') updateAnnouncementTicker();
                    });
                }
            }

            const resetBtn = document.getElementById('resetTimetableBtn');
            if (resetBtn) resetBtn.classList.toggle('d-none', role !== 'ADMIN');

            const resourcesBtn = document.getElementById('manageResourcesBtn');
            if (resourcesBtn) {
                if (role === 'ADMIN') {
                    resourcesBtn.classList.remove('d-none');
                    resourcesBtn.classList.add('d-flex');
                } else {
                    resourcesBtn.classList.add('d-none');
                    resourcesBtn.classList.remove('d-flex');
                }
            }

            const notifAdminForm = document.getElementById('periodNotificationAdminForm');
            if (notifAdminForm) notifAdminForm.classList.toggle('d-none', !(role === 'ADMIN' || role === 'FACULTY'));

            const subBtn = document.getElementById('substitutionBtn');
            if (subBtn) {
                if (role === 'STUDENT') {
                    subBtn.classList.add('d-none');
                    subBtn.classList.remove('d-flex');
                } else {
                    subBtn.classList.remove('d-none');
                    subBtn.classList.add('d-flex');
                }
            }

            const rosterManageBtn = document.getElementById('manageRosterBtn');
            if (rosterManageBtn) {
                if (role === 'ADMIN' || role === 'FACULTY') {
                    rosterManageBtn.classList.remove('d-none');
                    rosterManageBtn.classList.add('d-flex');
                    rosterManageBtn.style.display = '';
                } else {
                    rosterManageBtn.classList.add('d-none');
                    rosterManageBtn.classList.remove('d-flex');
                    rosterManageBtn.style.display = 'none';
                }
            }

            const addStudentDirectBtn = document.getElementById('addStudentDirectBtn');
            if (addStudentDirectBtn) {
                if (role === 'FACULTY') {
                    addStudentDirectBtn.classList.remove('d-none');
                    addStudentDirectBtn.classList.add('d-flex');
                } else {
                    addStudentDirectBtn.classList.add('d-none');
                    addStudentDirectBtn.classList.remove('d-flex');
                }
            }

            const facultyDetailsBtn = document.getElementById('facultyDetailsBtn');
            if (facultyDetailsBtn) {
                facultyDetailsBtn.classList.toggle('d-none', role !== 'FACULTY');
                facultyDetailsBtn.classList.toggle('d-flex', role === 'FACULTY');
            }

            const classAdvisorBtn = document.getElementById('classAdvisorBtn');
            if (classAdvisorBtn) {
                classAdvisorBtn.classList.toggle('d-none', role !== 'FACULTY');
                classAdvisorBtn.classList.toggle('d-flex', role === 'FACULTY');
            }

            const adminViewFacultyBtn = document.getElementById('adminViewFacultyBtn');
            if (adminViewFacultyBtn) {
                adminViewFacultyBtn.classList.toggle('d-none', role !== 'ADMIN');
                adminViewFacultyBtn.classList.toggle('d-flex', role === 'ADMIN');
            }

            renderAdminResourcesUI();
            if (!silent) showToast(`Role switched to ${role}`, `Permissions updated for ${role} access.`);
        }

        // Open Edit Period Modal
        function openEditPeriodModal(day, pIdx, pData) {
            if (currentUserRole !== 'ADMIN' && currentUserRole !== 'FACULTY') {
                alert('Student view is read-only.');
                return;
            }
            document.getElementById('editDay').value = day;
            document.getElementById('editPeriod').value = pIdx;
            document.getElementById('editSlotLabel').value = `${day} - Period ${pIdx + 1}`;

            if (document.getElementById('editTypeTemporary')) {
                document.getElementById('editTypeTemporary').checked = true;
            }

            document.getElementById('editSubjectSelect').value = pData.sub || 'SE';
            document.getElementById('editFaculty').value = pData.faculty || 'Dr.S.K.Harikarthick, ASP/CSE';
            document.getElementById('editVenue').value = pData.venue || 'SF 04';
            document.getElementById('editCategory').value = pData.cat || 'cat-theory';
            if (typeof window.refreshTtSuggestionCatalog === 'function') {
                window.refreshTtSuggestionCatalog(false).then(() => {
                    if (window.checkEditPeriodFacultyConflict) window.checkEditPeriodFacultyConflict();
                });
            } else if (window.checkEditPeriodFacultyConflict) {
                window.checkEditPeriodFacultyConflict();
            }

            const modal = new bootstrap.Modal(document.getElementById('editPeriodModal'));
            modal.show();
        }

        // Subject Select Auto-fill helper
        function onSubjectSelectChange() {
            const sub = document.getElementById('editSubjectSelect').value;
            const ref = courseReferenceList.find(c => c.short === sub);
            if (ref) {
                document.getElementById('editFaculty').value = ref.faculty;
                document.getElementById('editVenue').value = ref.venue || '';
                if (sub === 'ALT') {
                    document.getElementById('editCategory').value = 'cat-alt';
                } else if (sub.includes('LAB')) {
                    document.getElementById('editCategory').value = 'cat-lab';
                }
            }
            if (window.checkEditPeriodFacultyConflict) window.checkEditPeriodFacultyConflict();
        }

        // Set Quick Wednesday ALT
        function setAsWednesdayALT() {
            document.getElementById('editSubjectSelect').value = 'ALT';
            document.getElementById('editFaculty').value = 'Placement Team';
            document.getElementById('editVenue').value = 'SF 05';
            document.getElementById('editCategory').value = 'cat-alt';
            if (window.checkEditPeriodFacultyConflict) window.checkEditPeriodFacultyConflict();
        }

        window.checkEditPeriodFacultyConflict = function () {
            const alertEl = document.getElementById('editPeriodConflictAlert');
            const day = (document.getElementById('editDay')?.value || '').trim();
            const pIdx = parseInt(document.getElementById('editPeriod')?.value || '0', 10);
            const fac = (document.getElementById('editFaculty')?.value || '').trim();
            const conflict = (typeof window.findFacultyClassConflict === 'function')
                ? window.findFacultyClassConflict(fac, day, pIdx + 1, typeof currentSection !== 'undefined' ? currentSection : '')
                : null;
            if (alertEl) {
                if (conflict) {
                    alertEl.className = 'alert alert-warning py-2 px-3 small mb-3';
                    alertEl.innerHTML = `<i class="fa-solid fa-triangle-exclamation me-1"></i><strong>Faculty Already Assigned:</strong> ${conflict.message}`;
                } else {
                    alertEl.className = 'alert alert-warning py-2 px-3 small d-none mb-3';
                    alertEl.textContent = '';
                }
            }
            return conflict;
        };

        function _syncSectionTimetableAndRefreshFaculty(sectionName, explicitGrid) {
            if (!sectionName || !localStorage.getItem('jwt_token')) return;
            const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
            let grid = explicitGrid;
            if (!grid && timetableData && timetableData[sectionName]) {
                grid = {};
                days.forEach(d => {
                    grid[d] = {};
                    const dayArr = Array.isArray(timetableData[sectionName][d]) ? timetableData[sectionName][d] : [];
                    for (let i = 0; i < 8; i++) {
                        const slot = dayArr[i] || {};
                        const sub = (slot.sub || '').trim();
                        const colKey = i === 7 ? 'ACT' : ('P' + (i + 1));
                        if (!sub || sub === 'FREE' || sub === '-') {
                            grid[d][colKey] = '';
                        } else {
                            const fac = (slot.faculty || '').trim();
                            const ven = (slot.venue || '').trim();
                            grid[d][colKey] = [sub, fac === '-' ? '' : fac, ven === '-' ? '' : ven].filter(Boolean).join(', ');
                        }
                    }
                });
            }
            if (!grid) return;
            const secObj = (window.dbSectionsCache || []).find(s => String(s.sectionName || '').toLowerCase() === String(sectionName).toLowerCase());
            const sem = (secObj && secObj.semester) ? parseInt(secObj.semester, 10) : (parseInt(window.currentTimetableSemester || '3', 10) || 3);
            apiFetch('/api/timetable/save-manual', {
                method: 'POST',
                body: JSON.stringify({ section: sectionName, semester: sem, grid })
            }).then(async res => {
                if (res && res.ok) {
                    if (typeof window.invalidateTtSuggestionCatalog === 'function') window.invalidateTtSuggestionCatalog(true);
                    if (typeof window.syncFacultyPersonalTtFromBackend === 'function') {
                        await window.syncFacultyPersonalTtFromBackend();
                        if (typeof window.renderFacultyPersonalTT === 'function') window.renderFacultyPersonalTT();
                    }
                } else if (res && res.status === 409) {
                    const errBody = await res.json().catch(() => ({}));
                    showToast('Faculty Already Assigned', errBody.error || 'Faculty is already assigned to another class for this period.', 'warning');
                }
            }).catch(err => console.warn('Could not sync section edit to backend:', err));
        }

        // Save Period Changes
        function savePeriodChanges() {
            const day = document.getElementById('editDay').value;
            const pIdx = parseInt(document.getElementById('editPeriod').value);

            const sub = document.getElementById('editSubjectSelect').value;
            const faculty = document.getElementById('editFaculty').value;
            const venue = document.getElementById('editVenue').value;
            const cat = document.getElementById('editCategory').value;

            const isTemporary = document.getElementById('editTypeTemporary') && document.getElementById('editTypeTemporary').checked;
            const conflict = window.checkEditPeriodFacultyConflict ? window.checkEditPeriodFacultyConflict() : null;
            if (conflict && !isTemporary && sub && sub.toUpperCase() !== 'FREE') {
                showToast('Faculty Already Assigned', conflict.message, 'danger');
                return;
            }

            if (isTemporary) {
                const dateStr = todayDateStr();
                const key = substitutionKey(dateStr, currentSection, day, pIdx);
                const originalSlot = timetableData[currentSection] && timetableData[currentSection][day] && timetableData[currentSection][day][pIdx]
                    ? timetableData[currentSection][day][pIdx] : null;

                substitutions[key] = {
                    date: dateStr,
                    section: currentSection,
                    day: day,
                    pIdx: pIdx,
                    originalFaculty: originalSlot ? originalSlot.faculty : 'Unknown',
                    substituteFaculty: faculty,
                    reason: `Temporary override: ${sub} in ${venue}`
                };
                saveSubstitutions();
                createFacultyChangeNotification(day, pIdx, null, null, currentSection);
                showToast('Temporary Override Saved!', `Assigned ${faculty} to Period ${pIdx + 1} today only. SMS sent to students.`);
            } else {
                if (!timetableData[currentSection]) {
                    timetableData[currentSection] = {};
                    ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'].forEach(day => {
                        timetableData[currentSection][day] = Array(7).fill({ sub: 'FREE', code: '-', faculty: '-', venue: '-', cat: 'cat-theory' });
                    });
                }
                const originalSlot = timetableData[currentSection][day] && timetableData[currentSection][day][pIdx]
                    ? JSON.parse(JSON.stringify(timetableData[currentSection][day][pIdx])) : null;
                const updatedSlot = { sub, faculty, venue, cat, code: 'MODIFIED' };
                timetableData[currentSection][day][pIdx] = updatedSlot;

                saveTimetableEdit(currentSection, day, pIdx, updatedSlot);
                _syncSectionTimetableAndRefreshFaculty(currentSection);
                createFacultyChangeNotification(day, pIdx, originalSlot, updatedSlot, currentSection);
                showToast('Period Permanently Updated!', `Updated base schedule for ${day} Period ${pIdx + 1}. SMS sent to students.`);
            }

            renderTimetableGrid();
            if (typeof renderTodaysSubstitutions === 'function') renderTodaysSubstitutions();

            const modalEl = document.getElementById('editPeriodModal');
            const modal = bootstrap.Modal.getInstance(modalEl);
            modal.hide();
        }

        // Quick Wednesday ALT Preset
        function quickAssignWednesdayALT() {
            if (!timetableData['II CSE C']) return;
            // Wednesday Period 4 (index 3) and Period 5 (index 4)
            const altSlot = { sub: 'ALT', code: 'U23EM753', faculty: 'Placement Team', venue: 'SF 05', cat: 'cat-alt' };
            timetableData['II CSE C']['Wednesday'][3] = altSlot;
            timetableData['II CSE C']['Wednesday'][4] = altSlot;
            saveTimetableEdit('II CSE C', 'Wednesday', 3, altSlot);
            saveTimetableEdit('II CSE C', 'Wednesday', 4, altSlot);

            renderTimetableGrid();
            showToast('Placement ALT Assigned!', 'Wednesday 4th & 5th Periods successfully set to Advanced Logical Thinking (Placement Team - SF 05).');
        }

        // Filter Change Handler
        function onFilterChange() {
            const deptEl = document.getElementById('deptSelect');
            const secEl = document.getElementById('sectionSelect');
            if (!deptEl || !secEl) return;

            currentDept = deptEl.value;
            currentSection = secEl.value;
            localStorage.setItem('sece_last_viewed_dept', currentDept);
            localStorage.setItem('sece_last_viewed_section', currentSection);

            const customTitle = localStorage.getItem('sece_custom_tt_title_' + currentSection);
            if (customTitle) {
                if (document.getElementById('ttTitleHeader')) {
                    document.getElementById('ttTitleHeader').innerText = customTitle;
                }
            } else {
                if (document.getElementById('ttTitleHeader')) {
                    document.getElementById('ttTitleHeader').innerText = `Class Timetable - Academic Schedule (${currentDept} - ${currentSection})`;
                }
            }

            window.updateBannerHeaders(currentSection);

            const placeholder = document.getElementById('adminTTPlaceholder');
            const ttArea = document.getElementById('timetableCaptureArea');
            const refArea = document.getElementById('referenceTableArea');

            if (getEffectiveRole() === 'ADMIN' && (!currentSection || currentSection === '')) {
                if (placeholder) placeholder.classList.remove('d-none');
                if (ttArea) ttArea.classList.add('d-none');
                if (refArea) refArea.classList.add('d-none');
            } else {
                if (placeholder) placeholder.classList.add('d-none');
                if (ttArea) ttArea.classList.remove('d-none');
                if (refArea) refArea.classList.remove('d-none');
            }

            renderTimetableGrid();
            renderStudentsRoster();
        }

        // Manage Students & Sections Roster Handlers
        function currentStudentRecord() {
            let username = localStorage.getItem('sece_logged_in_user');
            let userInfo = null;
            try {
                userInfo = JSON.parse(localStorage.getItem('user_info'));
                if (userInfo && userInfo.username) username = userInfo.username;
            } catch (e) { }
            if (!username) return null;

            if (username === '25cs316') {
                return {
                    id: 99999,
                    roll: '25cs316',
                    firstName: 'Shiv',
                    name: 'Shiv',
                    email: 'shiv@test.com',
                    collegeEmail: 'shiv@sece.ac.in',
                    phone: '9999999293',
                    username: '25cs316',
                    sec: 'II CSE C'
                };
            }
            const student = (typeof studentsRoster !== 'undefined' ? studentsRoster : []).find(s => (s.username || String(s.roll || '').toLowerCase()) === username.toLowerCase());

            if (student) return student;

            // Fallback for API authenticated students not in mock roster
            if (userInfo && userInfo.role === 'ROLE_STUDENT') {
                return {
                    id: 99999,
                    roll: userInfo.username,
                    firstName: userInfo.name || userInfo.username,
                    name: userInfo.name || userInfo.username,
                    email: '-',
                    collegeEmail: '-',
                    phone: '0000000000',
                    username: userInfo.username,
                    sec: 'II CSE A'
                };
            }
            return null;
        }

        function maskStudentPhone(phone) {
            const digits = safetyNormalizePhone(phone);
            return digits ? digits.slice(-4) : '-';
        }

        function renderStudentsRoster() {
            if (typeof window.renderEnrolledStudentsRoster === 'function') {
                window.renderEnrolledStudentsRoster();
            }
            const tbody = document.getElementById('studentRosterBody');
            if (!tbody) return;
            tbody.innerHTML = '';
            const canManage = canManageStudents();
            const isStudent = currentUserRole === 'STUDENT';

            const visibleStudents = isStudent ? (currentStudentRecord() ? [currentStudentRecord()] : []) : studentsRoster;

            // Roster count on the students tab shows total available
            const rosterCountEl = document.getElementById('rosterCount');
            if (rosterCountEl) rosterCountEl.innerText = isStudent ? visibleStudents.length : studentsRoster.length;

            // Class Strength badge shows only the currently selected section's strength
            const strengthBadge = document.getElementById('classStrengthBadge');
            if (strengthBadge && !isStudent) {
                const activeSec = document.getElementById('sectionSelect') ? document.getElementById('sectionSelect').value : currentSection;
                const sectionCount = studentsRoster.filter(s => {
                    const sn = (s.section && (s.section.sectionName || s.section.name)) || s.sec || '';
                    return sn.trim().toLowerCase() === String(activeSec).trim().toLowerCase();
                }).length;
                strengthBadge.innerText = `${sectionCount} Students`;
            }

            const table = tbody.closest('table');
            const thead = table ? table.querySelector('thead tr') : null;
            if (thead) {
                thead.innerHTML = isStudent
                    ? '<th>Register Number</th><th>Roll Number</th><th>Name</th><th>Department & Sec</th><th>Mobile</th><th>Parent Mobile 1</th><th>Parent Mobile 2</th>'
                    : currentUserRole === 'ADMIN' ? '<th>Register Number</th><th>Roll Number</th><th>Name</th><th>Department & Sec</th><th>Username</th><th>Password</th><th>Personal Email</th><th>College Mail ID</th><th>Phone</th><th>Parent 1</th><th>Parent 2</th><th class="text-center">Action</th>' : '<th>Register Number</th><th>Roll Number</th><th>Name</th><th>Department & Sec</th><th>Username</th><th>Personal Email</th><th>College Mail ID</th><th>Phone</th><th>Parent 1</th><th>Parent 2</th><th class="text-center">Action</th>';
            }

            if (visibleStudents.length === 0) {
                tbody.innerHTML = `<tr><td colspan="${isStudent ? 7 : (currentUserRole === 'ADMIN' ? 12 : 11)}" class="text-center text-muted py-3">${isStudent ? 'Your enrolled student profile was not found.' : 'No students saved yet. Use "Add New Student" above to enroll one.'
                    }</td></tr>`;
            }

            visibleStudents.forEach((s, idx) => {
                const username = s.username || s.roll;
                const tr = document.createElement('tr');
                if (isStudent) {
                    tr.innerHTML = `
                <td><strong class="text-info">${escapeHtml(s.registerNumber || s.roll || '-')}</strong></td>
                <td>${escapeHtml(s.rollNumber || '-')}</td>
                <td>${escapeHtml(_getStudentDisplayName(s))}</td>
                <td>${escapeHtml(s.sec || '-')}</td>
                <td>${maskStudentPhone(s.phone)}</td>
                <td>${maskStudentPhone(s.parentPhone1)}</td>
                <td>${maskStudentPhone(s.parentPhone2)}</td>`;
                } else {
                    const actualIdx = studentsRoster.indexOf(s);
                    tr.innerHTML = `
                <td><strong class="text-info">${escapeHtml(s.registerNumber || s.roll || '-')}</strong></td>
                <td>${escapeHtml(s.rollNumber || '-')}</td>
                <td>${escapeHtml(_getStudentDisplayName(s))}</td>
                <td>${escapeHtml(s.sec || '-')}</td>
                <td>${escapeHtml(username || '-')}</td>
                ${currentUserRole === 'ADMIN' ? `<td><code class="text-warning">${escapeHtml(getStoredPassword(username) || getStudentPassword(s))}</code></td>` : ''}
                <td>${escapeHtml(s.email || '-')}</td>
                <td>${escapeHtml(s.collegeEmail || '-')}</td>
                <td>${escapeHtml(s.phone || '-')}</td>
                <td>${escapeHtml(s.parentPhone1 || '-')}</td>
                <td>${escapeHtml(s.parentPhone2 || '-')}</td>
                <td class="text-nowrap">${canManage ? `<button class="btn btn-sm btn-outline-warning me-1" onclick="window.editPersistentStudent(${s.id || `'${s.registerNumber || s.roll}'`})" title="Edit student"><i class="fa-solid fa-pen"></i></button><button class="btn btn-sm btn-outline-danger" onclick="removeStudent(${actualIdx})"><i class="fa-solid fa-trash"></i></button>` : '<span class="badge bg-secondary">View Only</span>'}</td>`;
                }
                tbody.appendChild(tr);
            });


            const addBtn = document.getElementById('addStudentBtn');
            if (addBtn) addBtn.classList.toggle('d-none', !canManage || currentUserRole === 'ADMIN');
            const managementNote = document.getElementById('studentManagementNote');
            if (managementNote) {
                managementNote.innerText = isStudent
                    ? 'Student view: only your own profile is shown. Personal/college email and full mobile numbers are hidden.'
                    : 'Faculty/Admin view: complete enrolled-student contact details are visible.';
            }
        }

        function saveFacultyEmail(index) {
            if (!(currentUserRole === 'ADMIN' || currentUserRole === 'FACULTY')) {
                alert('Only Faculty and Admin can manage faculty email details.');
                return;
            }
            const staff = staffDirectory[index];
            if (!staff) return;
            const fu = buildGeneratedUsername('FACULTY', staff.name);
            const myUsername = String(localStorage.getItem('sece_logged_in_user') || '').toLowerCase();
            if (currentUserRole !== 'ADMIN' && fu !== myUsername) {
                alert('Faculty can update only their own email details.');
                return;
            }
            const collegeEl = document.querySelector(`.faculty-college-email[data-index="${index}"]`);
            const collegeEmail = collegeEl ? collegeEl.value.trim().toLowerCase() : '';
            const emailRe = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
            if (!emailRe.test(collegeEmail)) {
                alert('College Mail ID is compulsory and must be a valid email address.');
                return;
            }
            staff.collegeEmail = collegeEmail;
            saveStaffDirectory();
            renderStudentsRoster();
            showToast('Faculty Email Saved', `${staff.name} college email was saved successfully.`);
        }

        function toggleAddStudentForm() {
            const card = document.getElementById('addStudentCard');
            card.classList.toggle('d-none');
        }

        function buildCanonicalStudentSection(courseId, deptId, secId, semester) {
            const toRomanYr = v => ({ '1': 'I', '2': 'II', '3': 'III', '4': 'IV', 'I': 'I', 'II': 'II', 'III': 'III', 'IV': 'IV' }[String(v || '').trim().toUpperCase()] || '');
            const semNum = parseInt(semester, 10) || 3;
            const yrFromSem = toRomanYr(Math.ceil(semNum / 2)) || 'II';
            const rawSec = String(secId || '').trim().replace(/\s+/g, ' ');
            const fullSecMatch = rawSec.match(/^(I|II|III|IV|[1-4])\s+([A-Za-z&.-]+)\s+([A-Za-z0-9]+)$/i);
            if (fullSecMatch) {
                return `${toRomanYr(fullSecMatch[1]) || yrFromSem} ${fullSecMatch[2].toUpperCase()} ${fullSecMatch[3].toUpperCase()}`;
            }
            const yrPart = toRomanYr(courseId) || yrFromSem;
            const deptClean = String(deptId || 'CSE').trim().toUpperCase();
            const secLetter = (rawSec.split(/\s+/).pop() || 'A').toUpperCase();
            return `${yrPart} ${deptClean} ${secLetter}`;
        }

        function handleAddStudent(e) {
            e.preventDefault();
            if (!ensureStudentManagementAccess()) return;

            const fName = document.getElementById('rsFirstName').value;
            const rollNoInput = document.getElementById('rsLastName').value;
            const regNo = document.getElementById('rsRegNo').value.replace(/\D/g, '').slice(0, 12);
            if (!/^\d{12}$/.test(regNo)) {
                alert('Register Number must be a 12-digit integer number.');
                return;
            }
            const email = document.getElementById('rsEmail').value.trim().toLowerCase();
            const collegeEmail = document.getElementById('rsCollegeEmail').value.trim().toLowerCase();
            const phone = safetyNormalizePhone(document.getElementById('rsPhone').value);
            const parentPhone1 = safetyNormalizePhone(document.getElementById('rsParentPhone1').value);
            const parentPhone2 = safetyNormalizePhone(document.getElementById('rsParentPhone2').value);
            const residentType = document.getElementById('rsResidentType').value;
            const hostelBlock = residentType === 'Hosteller' ? document.getElementById('rsHostelBlock').value.trim() : null;
            const roomNumber = residentType === 'Hosteller' ? document.getElementById('rsRoomNumber').value.trim() : null;
            const deptId = document.getElementById('rsDept').value.trim();
            const courseId = document.getElementById('rsCourse').value.trim();
            const secId = document.getElementById('rsSection').value.trim();
            const semester = document.getElementById('rsSemester').value;

            if (!collegeEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(collegeEmail)) {
                alert('College Mail ID is compulsory and must be a valid email address.');
                return;
            }
            if (!/^\d{10}$/.test(phone) || !/^\d{10}$/.test(parentPhone1)) {
                alert('Student mobile and Parent Mobile 1 must each contain exactly 10 digits.');
                return;
            }
            if (parentPhone2 && !/^\d{10}$/.test(parentPhone2)) {
                alert('Parent Mobile 2 must contain exactly 10 digits when provided.');
                return;
            }
            if (residentType === 'Hosteller' && (!hostelBlock || !roomNumber)) {
                alert('Hostel Block and Room Number are required for Hostellers.');
                return;
            }
            if (studentsRoster.some(s => String(s.roll || s.registerNumber || '').toLowerCase() === regNo.toLowerCase())) {
                alert('That roll number is already enrolled.');
                return;
            }

            const firstName = fName.trim();
            const lastName = '';
            const rollNumber = rollNoInput.trim();

            const deptCourseMap = {
                'CSE': 'BTECH-CSE',
                'IT': 'BTECH-IT',
                'AI&DS': 'BTECH-AIDS',
                'AI&ML': 'BTECH-AIML',
                'ECE': 'BTECH-ECE'
            };
            const actualCourseId = deptCourseMap[deptId] || 'BTECH-' + deptId;
            const fullSectionName = buildCanonicalStudentSection(courseId, deptId, secId, semester);

            const payload = {
                registerNumber: regNo,
                rollNumber: rollNumber,
                firstName: firstName,
                lastName: lastName,
                email: email || collegeEmail,
                collegeEmail: collegeEmail,
                phone: phone,
                parentPhone1: parentPhone1,
                parentPhone2: parentPhone2 || null,
                residentType: residentType,
                hostelBlock: hostelBlock,
                roomNumber: roomNumber,
                semester: parseInt(semester),
                department: { name: deptId },
                course: { name: actualCourseId },
                section: { sectionName: fullSectionName }
            };

            apiFetch('/api/students', {
                method: 'POST',
                body: JSON.stringify(payload)
            }).then(async res => {
                if (res.ok) {
                    const username = regNo;
                    const newStudent = { roll: regNo, rollNumber: rollNumber, name: firstName, sec: fullSectionName, email, collegeEmail, phone, parentPhone1, parentPhone2, residentType, hostelBlock, roomNumber, username, registerNumber: regNo };
                    studentsRoster.push(newStudent);
                    saveStudents();
                    if (typeof loadRecentStudents === 'function') loadRecentStudents();
                    renderStudentsRoster();
                    renderSectionsList();
                    document.getElementById('addStudentForm').reset();
                    toggleAddStudentForm();
                    showToast('Student Enrolled & Saved!', `Added ${firstName}. Username: ${username}. Initial password: ${getStudentPassword(newStudent)}.`);
                } else {
                    const errText = await res.text().catch(() => res.status);
                    alert("Failed to add student: " + errText);
                }
            }).catch(err => {
                console.error(err);
                alert("Error connecting to backend while adding student.");
            });
        }

        function removeStudent(idx) {
            if (!ensureStudentManagementAccess()) return;

            if (!confirm('Are you sure you want to delete this student permanently?')) return;

            const removed = studentsRoster.splice(idx, 1)[0];
            saveStudents();
            renderStudentsRoster();
            showToast('Student Removed', `Removed ${removed.name} from section roster.`);

            if (removed && removed.id) {
                apiFetch(`/api/students/${removed.id}`, { method: 'DELETE' }).then(res => {
                    if (res.ok) loadRecentStudents();
                }).catch(err => console.error(err));
            }
        }

        // Add / Remove Section
        function populateSectionSelects() {
            const deptSelect = document.getElementById('deptSelect');
            if (deptSelect) {
                const uniqueDepts = [...new Set(activeSections.map(s => s.dept))]
                    .filter(d => d && d !== 'Select Department...' && d.trim() !== '')
                    .sort();

                let deptHTML = '<option value="">Select Dept...</option>';
                uniqueDepts.forEach(d => {
                    deptHTML += `<option value="${d}">${d}</option>`;
                });
                deptSelect.innerHTML = deptHTML;

                if (typeof currentDept !== 'undefined' && currentDept) {
                    const exists = uniqueDepts.includes(currentDept);
                    if (exists) deptSelect.value = currentDept;
                }
            }
            const deptVal = deptSelect ? deptSelect.value : null;

            // Only include actual <select> elements in this iteration
            const selects = [document.getElementById('sectionSelect')];
            selects.forEach(select => {
                if (!select) return;
                let current = select.value;
                if (current === '' && typeof currentSection !== 'undefined' && currentSection) {
                    current = currentSection;
                }
                let prefix = '<option value="">-- Select Section --</option>';

                let filtered = [...activeSections];
                // Filter the main section select by the currently selected department, if any
                if (select.id === 'sectionSelect' && deptVal) {
                    filtered = filtered.filter(s => s.dept === deptVal);
                }

                const sortedSections = filtered.sort((a, b) => a.name.localeCompare(b.name));
                select.innerHTML = prefix + sortedSections.map(s =>
                    `<option value="${s.name.replace(/"/g, '&quot;')}">${s.name} [${s.classroom}]</option>`
                ).join('');
                if (filtered.some(s => s.name === current)) select.value = current;
            });

            // Populate the <datalist> elements used for typing sections
            const datalists = [document.getElementById('stdSecList'), document.getElementById('sectionDatalist'), document.getElementById('rosterFilterDatalist')];
            const sortedDatalistOptions = [...activeSections].sort((a, b) => a.name.localeCompare(b.name));
            const datalistHTML = sortedDatalistOptions.map(s =>
                `<option value="${s.name.replace(/"/g, '&quot;')}">${s.name}</option>`
            ).join('');

            datalists.forEach(dl => {
                if (dl) dl.innerHTML = datalistHTML;
            });
        }

        function _getAdminEnrolledVenuesList() {
            const builtInVenueNames = new Set([
                'SF 04', 'SF 05', 'Library', 'Intel AI Lab', 'Full Stack Lab', 'Cloud & DevOps Lab', 'COE Lab', '1CloudHub'
            ]);
            courseReferenceList.forEach(c => { if (c.venue && c.venue !== '-' && c.venue !== 'TBD') builtInVenueNames.add(c.venue.trim()); });
            activeSections.forEach(s => { if (s.classroom && s.classroom !== '-' && s.classroom !== 'TBD') builtInVenueNames.add(s.classroom.trim()); });

            let builtInVenueOverrides = {};
            let hiddenBuiltInVenues = [];
            try {
                builtInVenueOverrides = JSON.parse(localStorage.getItem('sece_builtin_venue_overrides') || '{}');
                hiddenBuiltInVenues = JSON.parse(localStorage.getItem('sece_hidden_builtin_venues') || '[]');
            } catch (e) { }

            const customList = (Array.isArray(adminResources.venues) ? adminResources.venues : []).map(v => ({
                name: String(v.name || v || '').trim(),
                type: v.type || 'Custom',
                block: v.block || '',
                capacity: v.capacity || '',
                isCustom: true
            })).filter(v => v.name);

            const builtInList = Array.from(builtInVenueNames)
                .filter(name => !hiddenBuiltInVenues.includes(name))
                .map(origName => {
                    const ov = builtInVenueOverrides[origName] || {};
                    return {
                        name: ov.name || origName,
                        type: ov.type || 'Built-in',
                        block: ov.block || '',
                        capacity: ov.capacity || '',
                        isCustom: false
                    };
                });

            return { customList, builtInList };
        }

        async function _loadReadOnlyEnrolledCatalog() {
            const deptsEl = document.getElementById('viewEnrolledDeptsBadges');
            const secBody = document.getElementById('viewEnrolledSectionsTableBody');
            const venueBody = document.getElementById('viewEnrolledVenuesBody');
            if (!deptsEl && !secBody && !venueBody) return;

            const esc = v => String(v ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
            try {
                const fetchFn = (typeof apiFetch === 'function') ? apiFetch : fetch;
                const [secRes, deptRes, roomRes, labRes, customVenueRes, ttRes] = await Promise.all([
                    fetchFn('/api/sections').catch(() => null),
                    fetchFn('/api/departments').catch(() => null),
                    fetchFn('/api/classrooms').catch(() => null),
                    fetchFn('/api/laboratories').catch(() => null),
                    fetchFn('/api/operations/custom-venues').catch(() => null),
                    fetchFn('/api/timetable').catch(() => null)
                ]);

                const sections = (secRes && secRes.ok) ? await secRes.json() : [];
                const depts = (deptRes && deptRes.ok) ? await deptRes.json() : [];
                const rooms = (roomRes && roomRes.ok) ? await roomRes.json() : [];
                const labs = (labRes && labRes.ok) ? await labRes.json() : [];
                const customVenues = (customVenueRes && customVenueRes.ok) ? await customVenueRes.json() : [];
                const ttEntries = (ttRes && ttRes.ok) ? await ttRes.json() : [];

                if (deptsEl) {
                    const deptMap = new Map();
                    (Array.isArray(depts) ? depts : []).forEach(d => {
                        const code = String(d.code || d.name || '').trim();
                        if (code) deptMap.set(code.toUpperCase(), { code, name: d.name || code });
                    });
                    (Array.isArray(sections) ? sections : []).forEach(s => {
                        const code = String(s.course?.department?.code || s.course?.department?.name || '').trim();
                        if (code && !deptMap.has(code.toUpperCase())) deptMap.set(code.toUpperCase(), { code, name: s.course?.department?.name || code });
                    });
                    (Array.isArray(activeSections) ? activeSections : []).forEach(s => {
                        const code = String(s.dept || '').trim();
                        if (code && !deptMap.has(code.toUpperCase())) deptMap.set(code.toUpperCase(), { code, name: code });
                    });
                    const deptList = Array.from(deptMap.values());
                    deptsEl.innerHTML = deptList.length > 0
                        ? deptList.map(d => `<span class="badge bg-primary px-3 py-2">${esc(d.code)}${d.name && d.name !== d.code ? ` — ${esc(d.name)}` : ''}</span>`).join('')
                        : '<span class="text-muted small">No departments enrolled yet.</span>';
                }

                if (secBody) {
                    const cleanSecs = (Array.isArray(sections) ? sections : []).filter(s => s.sectionName && !/^\d+\s+CSE\s+II\s+CSE/i.test(s.sectionName));
                    const mergedRows = [];
                    const seenSec = new Set();
                    cleanSecs.forEach(s => {
                        const nm = String(s.sectionName || '').trim();
                        if (nm) { seenSec.add(nm.toLowerCase()); mergedRows.push(s); }
                    });
                    (Array.isArray(activeSections) ? activeSections : []).forEach((a, idx) => {
                        const nm = String(a.name || '').trim();
                        if (nm && !seenSec.has(nm.toLowerCase())) {
                            seenSec.add(nm.toLowerCase());
                            mergedRows.push({
                                id: idx + 1000,
                                sectionName: nm,
                                course: { code: 'BTECH-' + (a.dept || 'CSE'), department: { code: a.dept || '-' } },
                                classroom: a.classroom || '-',
                                year: '',
                                semester: ''
                            });
                        }
                    });

                    if (mergedRows.length === 0) {
                        secBody.innerHTML = '<tr><td colspan="6" class="text-center text-muted py-3">No sections enrolled yet.</td></tr>';
                    } else {
                        secBody.innerHTML = mergedRows.map((s, idx) => {
                            const secName = s.sectionName || s.name || '-';
                            const deptCode = s.course?.department?.code || s.course?.department?.name || (secName.split(/\s+/)[1] || '-');
                            const classCode = s.course?.code || s.course?.name || ('BTECH-' + deptCode);
                            const localMatch = (Array.isArray(activeSections) ? activeSections : []).find(a => String(a.name || '').toLowerCase() === secName.toLowerCase());
                            let venue = s.classroom || (localMatch ? localMatch.classroom : '') || '';
                            if (!venue && Array.isArray(ttEntries)) {
                                const ttHit = ttEntries.find(e =>
                                    String(e.sectionName || e.section?.sectionName || '').toLowerCase() === secName.toLowerCase()
                                    && (e.roomNumber || e.classroom?.roomNumber)
                                );
                                if (ttHit) venue = ttHit.roomNumber || ttHit.classroom?.roomNumber || '';
                            }
                            const yrSem = [s.year ? `Year ${s.year}` : '', s.semester ? `Sem ${s.semester}` : ''].filter(Boolean).join(' • ') || '-';
                            return `
                            <tr>
                                <td class="text-muted">${idx + 1}</td>
                                <td><strong class="text-info">${esc(secName)}</strong></td>
                                <td>${esc(classCode)}</td>
                                <td><span class="badge bg-primary">${esc(deptCode)}</span></td>
                                <td><span class="badge bg-secondary">${esc(venue || 'TBA')}</span></td>
                                <td>${esc(yrSem)}</td>
                            </tr>`;
                        }).join('');
                    }
                }

                if (venueBody) {
                    const venueMap = new Map();
                    const addVenueEntry = (entry) => {
                        const nm = String(entry.name || '').trim();
                        if (!nm || nm === '-' || nm === 'TBD') return;
                        const key = nm.toLowerCase();
                        const prev = venueMap.get(key);
                        if (!prev) {
                            venueMap.set(key, {
                                name: nm,
                                building: entry.building || '-',
                                type: entry.type || 'Built-in',
                                capacity: entry.capacity || '-',
                                isCustom: !!entry.isCustom
                            });
                        } else {
                            if ((!prev.building || prev.building === '-') && entry.building && entry.building !== '-') prev.building = entry.building;
                            if ((!prev.capacity || prev.capacity === '-') && entry.capacity && entry.capacity !== '-') prev.capacity = entry.capacity;
                            if (entry.type && prev.type === 'Built-in') prev.type = entry.type;
                            if (entry.isCustom) prev.isCustom = true;
                        }
                    };

                    const { customList, builtInList } = _getAdminEnrolledVenuesList();
                    customList.forEach(v => addVenueEntry({
                        name: v.name,
                        building: v.block ? `Block ${v.block}` : '-',
                        type: v.type || 'Custom',
                        capacity: v.capacity || '-',
                        isCustom: true
                    }));
                    (Array.isArray(customVenues) ? customVenues : []).forEach(v => addVenueEntry({
                        name: v.name || v.venueName,
                        building: v.block ? `Block ${v.block}` : '-',
                        type: v.venueType || 'Custom',
                        capacity: v.capacity || '-',
                        isCustom: true
                    }));
                    builtInList.forEach(v => addVenueEntry({
                        name: v.name,
                        building: v.block ? `Block ${v.block}` : '-',
                        type: v.type || 'Built-in',
                        capacity: v.capacity || '-',
                        isCustom: false
                    }));
                    (Array.isArray(rooms) ? rooms : []).forEach(r => addVenueEntry({
                        name: r.roomNumber,
                        building: r.building || '-',
                        type: r.roomType || 'CLASSROOM',
                        capacity: r.capacity ?? '-'
                    }));
                    (Array.isArray(labs) ? labs : []).forEach(l => addVenueEntry({
                        name: l.labName,
                        building: l.building || '-',
                        type: l.labType || 'LAB',
                        capacity: l.capacity ?? '-'
                    }));

                    const combinedVenues = Array.from(venueMap.values());
                    venueBody.innerHTML = combinedVenues.length > 0
                        ? combinedVenues.map((v, idx) => `
                            <tr>
                                <td class="text-muted">${idx + 1}</td>
                                <td><strong class="text-success">${esc(v.name)}</strong>${v.isCustom ? ' <span class="badge bg-success ms-1" style="font-size:0.65rem;">Custom</span>' : ''}</td>
                                <td>${esc(v.building)}</td>
                                <td><span class="badge bg-secondary">${esc(v.type)}</span></td>
                                <td>${esc(v.capacity)}</td>
                            </tr>`).join('')
                        : '<tr><td colspan="5" class="text-center text-muted py-3">No venues enrolled yet.</td></tr>';
                }
            } catch (err) {
                console.warn('Could not load read-only enrolled catalog:', err);
            }
        }

        function renderSectionsList() {
            const ul = document.getElementById('sectionsList');
            const ul2 = document.getElementById('sectionsListOnly');
            if (ul) ul.innerHTML = '';
            if (ul2) ul2.innerHTML = '';

            activeSections.forEach((s, idx) => {
                if (ul) {
                    const li = document.createElement('li');
                    li.className = 'list-group-item bg-dark text-white border-secondary d-flex justify-content-between align-items-center py-2';
                    li.innerHTML = `
                <div><strong class="text-info">${s.name}</strong> <small class="text-muted">(${s.dept})</small>
                <br><small class="text-muted">Classroom: ${s.classroom}</small></div>
                <button class="btn btn-sm btn-outline-danger py-0 px-2" onclick="removeSection(${idx})"><i class="fa-solid fa-xmark"></i></button>`;
                    ul.appendChild(li);
                }

                if (ul2) {
                    const li2 = document.createElement('li');
                    li2.className = 'list-group-item bg-dark text-white border-secondary d-flex justify-content-between align-items-center py-2';
                    li2.innerHTML = `
                <div><strong class="text-info">${s.name}</strong> <small class="text-muted">(${s.dept})</small>
                <br><small class="text-muted">Classroom: ${s.classroom}</small></div>`;
                    ul2.appendChild(li2);
                }
            });
            populateSectionSelects();
            renderAdminResourcesUI();
            _loadReadOnlyEnrolledCatalog();
            if (typeof window.refreshPublishClassFilesCatalog === 'function') {
                window.refreshPublishClassFilesCatalog();
            }
        }

        function handleAddSection(e) {
            e.preventDefault();
            if (!ensureSectionManagementAccess()) return;
            const dept = document.getElementById('secDept').value.trim();
            const name = document.getElementById('secName').value.trim();
            const classroom = document.getElementById('secClassroom').value.trim();
            const capacityInput = document.getElementById('secCapacity');
            const capacity = capacityInput ? parseInt(capacityInput.value) : 60;

            if (activeSections.some(s => s.name.toLowerCase() === name.toLowerCase())) {
                alert('That class/section already exists.');
                return;
            }
            activeSections.push({ dept, name, classroom, capacity });
            saveSections();
            renderSectionsList();
            document.getElementById('addSectionForm').reset();
            showToast('Section Created!', `Created ${name} in ${classroom}.`);
        }

        function removeSection(idx) {
            if (!ensureSectionManagementAccess()) return;
            const removed = activeSections.splice(idx, 1)[0];
            saveSections();
            renderSectionsList();
            showToast('Section Removed', `Section ${removed.name} removed.`);
        }

        async function handleClassAdvisorLogin(e) {
            e.preventDefault();
            if (currentUserRole !== 'FACULTY') {
                alert('Class Advisor View is available only inside the Faculty view.');
                return;
            }
            const username = String(document.getElementById('advisorLoginUsername').value || '').trim().toLowerCase();
            const password = String(document.getElementById('advisorLoginPassword').value || '');

            let faculty = staffDirectory.find(s => buildClassAdvisorUsername(s.name) === username && s.classAdvisorFor);
            if (!faculty) {
                try {
                    const res = await apiFetch('/api/teachers');
                    if (res && res.ok) {
                        const dbTeachers = await res.json();
                        const hit = dbTeachers.find(t => {
                            if (!t.classAdvisorFor) return false;
                            const nm = t.displayName || t.name || `${t.firstName || ''} ${t.lastName || ''}`.trim();
                            const uname = (t.user && t.user.username) ? t.user.username.toLowerCase() : '';
                            return buildClassAdvisorUsername(nm) === username || buildClassAdvisorUsername(`${t.firstName || ''} ${t.lastName || ''}`) === username || uname === username;
                        });
                        if (hit) {
                            faculty = {
                                name: hit.name || `${hit.firstName || ''} ${hit.lastName || ''}`.trim(),
                                displayName: hit.displayName || hit.name,
                                classAdvisorFor: hit.classAdvisorFor,
                                userUsername: (hit.user && hit.user.username) ? hit.user.username : buildGeneratedUsername('FACULTY', hit.displayName || hit.name)
                            };
                        }
                    }
                } catch (_) { }
            } else if (!faculty.userUsername) {
                faculty = { ...faculty, userUsername: buildGeneratedUsername('FACULTY', faculty.name) };
            }

            if (!faculty) {
                alert('Invalid Class Advisor username or this faculty member is not assigned as a Class Advisor.');
                return;
            }
            const assignedSection = String(faculty.classAdvisorFor || '').trim();
            let verifiedAdvisor = (getClassAdvisorPassword(username) === password);
            if (!verifiedAdvisor && assignedSection) {
                // Also verify against backend Faculty account credentials (e.g. fkeerj012345 / password123)
                try {
                    const authUsername = (faculty.userUsername || username);
                    const authRes = await fetch('/api/auth/login', {
                        method: 'POST',
                        headers: { 'Content-Type': 'application/json' },
                        body: JSON.stringify({ username: authUsername, password })
                    });
                    if (authRes && authRes.ok) verifiedAdvisor = true;
                } catch (_) { }
            }
            if (!assignedSection || !verifiedAdvisor) {
                alert('Invalid Class Advisor username/password or advisor assignment.');
                return;
            }
            document.getElementById('classAdvisorLoginForm').reset();
            const loginModal = bootstrap.Modal.getInstance(document.getElementById('classAdvisorLoginModal'));
            if (loginModal) loginModal.hide();
            renderClassAdvisorStudents(assignedSection, faculty);
            const viewModal = new bootstrap.Modal(document.getElementById('classAdvisorViewModal'));
            viewModal.show();
        }

        window.renderClassAdvisorStudents = async function (section, faculty) {
            const body = document.getElementById('classAdvisorStudentsBody');
            const subtitle = document.getElementById('classAdvisorViewSubtitle');
            if (!body || !subtitle) return;

            subtitle.innerText = `${faculty.displayName || faculty.name} -” Class Advisor for ${section}`;
            body.innerHTML = '<div class="text-center py-3"><div class="spinner-border text-info" role="status"></div></div>';

            try {
                const res = await apiFetch('/api/students');
                if (!res.ok) throw new Error("Failed to load");
                const allStudents = await res.json();
                // Assume section in API matches section name loosely, or section.id.
                // The API returns section as object: { id: 1, name: "II CSE C", ... }
                const students = allStudents.filter(s => {
                    if (!s.section) return false;
                    const secName = (s.section.sectionName || s.section.name || '').trim();
                    return secName.toLowerCase() === String(section || '').trim().toLowerCase();
                });

                body.innerHTML = `
            <div class="d-flex justify-content-between align-items-center mb-2 flex-wrap gap-2">
                <div class="alert alert-info py-2 small mb-0 flex-grow-1">Only this Class Advisor's assigned class is shown.</div>
                <button class="btn btn-sm btn-success text-nowrap" onclick="document.getElementById('caAddStudentForm').classList.toggle('d-none')"><i class="fa-solid fa-user-plus me-1"></i> Add Student</button>
            </div>
            <div id="caQuizVisBar" class="p-2 px-3 rounded border border-info bg-dark mb-2 d-flex flex-wrap justify-content-between align-items-center gap-2">
                <div class="small">
                    <i class="fa-solid fa-clipboard-question text-info me-2"></i>
                    Student Quiz Option for <strong class="text-warning">${section}</strong>:
                    <span id="caQuizVisBadge" class="badge bg-secondary ms-1">Checking...</span>
                </div>
                <div class="d-flex gap-2">
                    <button type="button" class="btn btn-xs btn-outline-success py-1 px-2" onclick="window.toggleClassAdvisorQuizVisibility?.('${String(section).replace(/'/g, "\\'")}', true)">
                        <i class="fa-solid fa-eye me-1"></i> Enable Quiz
                    </button>
                    <button type="button" class="btn btn-xs btn-outline-danger py-1 px-2" onclick="window.toggleClassAdvisorQuizVisibility?.('${String(section).replace(/'/g, "\\'")}', false)">
                        <i class="fa-solid fa-eye-slash me-1"></i> Disable Quiz
                    </button>
                </div>
            </div>

            <div id="caAddStudentForm" class="card card-body bg-secondary border-0 mb-3 d-none">
                <h6 class="fw-bold text-warning mb-2">Register New Student</h6>
                <form onsubmit="window.handleClassAdvisorAddStudent(event, '${section}')">
                    <div class="row g-2 mb-2">
                        <div class="col-md-4">
                            <label class="form-label small mb-1">First Name <span class="text-danger">*</span></label>
                            <input type="text" id="caStdFirstName" class="form-control form-control-sm bg-dark text-white border-secondary" required />
                        </div>
                        <div class="col-md-4">
                            <label class="form-label small mb-1">Last Name <span class="text-danger">*</span></label>
                            <input type="text" id="caStdLastName" class="form-control form-control-sm bg-dark text-white border-secondary" required />
                        </div>
                        <div class="col-md-4">
                            <label class="form-label small mb-1">Register Number <span class="text-danger">*</span></label>
                            <input type="text" id="caStdRoll" inputmode="numeric" minlength="12" maxlength="12" pattern="\d{12}" title="Register Number must be a 12-digit integer number" oninput="this.value=this.value.replace(/\D/g,'').slice(0,12)" class="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. 718124230001" required />
                        </div>
                    </div>
                    <div class="row g-2 mb-2">
                        <div class="col-md-4">
                            <label class="form-label small mb-1">Personal Email <span class="text-danger">*</span></label>
                            <input type="email" id="caStdEmail" class="form-control form-control-sm bg-dark text-white border-secondary" required />
                        </div>
                        <div class="col-md-4">
                            <label class="form-label small mb-1">College Email <span class="text-danger">*</span></label>
                            <input type="email" id="caStdCollegeEmail" class="form-control form-control-sm bg-dark text-white border-secondary" required />
                        </div>
                        <div class="col-md-4">
                            <label class="form-label small mb-1">Mobile Number <span class="text-danger">*</span></label>
                            <input type="tel" id="caStdPhone" class="form-control form-control-sm bg-dark text-white border-secondary" required pattern="[0-9]{10}" />
                        </div>
                    </div>
                    <div class="row g-2 mb-2">
                        <div class="col-md-4">
                            <label class="form-label small mb-1">Parent 1 Mobile <span class="text-danger">*</span></label>
                            <input type="tel" id="caStdParent1" class="form-control form-control-sm bg-dark text-white border-secondary" required pattern="[0-9]{10}" />
                        </div>
                        <div class="col-md-4">
                            <label class="form-label small mb-1">Parent 2 Mobile <span class="text-muted">(Optional)</span></label>
                            <input type="tel" id="caStdParent2" class="form-control form-control-sm bg-dark text-white border-secondary" pattern="[0-9]{10}" />
                        </div>
                        <div class="col-md-4">
                            <label class="form-label small mb-1">Resident Type <span class="text-danger">*</span></label>
                            <select id="caStdResidentType" class="form-select form-select-sm bg-dark text-white border-secondary" required onchange="const el = document.getElementById('caHostelFields'); if (el) el.classList.toggle('d-none', this.value !== 'Hosteller');">
                                <option value="">Select...</option>
                                <option value="Hosteller">Hosteller</option>
                                <option value="Day Scholar">Day Scholar</option>
                            </select>
                        </div>
                    </div>
                    <div id="caHostelFields" class="row g-2 mb-2 d-none">
                        <div class="col-md-6">
                            <label class="form-label small mb-1">Hostel Block</label>
                            <input type="text" id="caStdHostelBlock" class="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. A Block" />
                        </div>
                        <div class="col-md-6">
                            <label class="form-label small mb-1">Room Number</label>
                            <input type="text" id="caStdRoomNumber" class="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. 204" />
                        </div>
                    </div>
                    <div class="row g-2 mb-3">
                        <div class="col-md-3">
                            <label class="form-label small mb-1">Department <span class="text-danger">*</span></label>
                            <input type="text" id="caStdDept" list="deptDatalist" class="form-control form-control-sm bg-dark text-white border-secondary" required placeholder="e.g. CSE" autocomplete="off" />
                        </div>
                        <div class="col-md-3">
                            <label class="form-label small mb-1">Class <span class="text-danger">*</span></label>
                            <input type="text" id="caStdCourse" list="courseDatalist" class="form-control form-control-sm bg-dark text-white border-secondary" required placeholder="e.g. BTECH-CSE" autocomplete="off" />
                        </div>
                        <div class="col-md-3">
                            <label class="form-label small mb-1">Section <span class="text-danger">*</span></label>
                            <input type="text" id="caStdSection" list="sectionDatalist" class="form-control form-control-sm bg-dark text-white border-secondary" required value="${section}" />
                        </div>
                        <div class="col-md-3">
                            <label class="form-label small mb-1">Semester <span class="text-danger">*</span></label>
                            <input type="number" id="caStdSemester" class="form-control form-control-sm bg-dark text-white border-secondary" required min="1" max="8" value="3" />
                        </div>
                    </div>
                    <button type="submit" class="btn btn-sm btn-primary font-semibold w-100"><i class="fa-solid fa-plus me-1"></i> Add Student</button>
                </form>
            </div>

            ${students.length === 0 ? '<div class="alert alert-warning mt-2">No students are currently enrolled in this class.</div>' : `
            <div class="p-3 rounded border border-warning bg-dark mb-3">
                <div class="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-2">
                    <h6 class="fw-bold text-warning mb-0"><i class="fa-solid fa-pen-to-square me-1"></i> Enrolled Students Semester Change</h6>
                    <span id="caSelectedCountBadge" class="badge bg-info text-dark">0 selected</span>
                </div>
                <div class="row g-2 align-items-end">
                    <div class="col-md-3">
                        <label class="form-label small text-muted mb-1">New Semester *</label>
                        <select id="caTargetSemSelect" class="form-select form-select-sm bg-dark text-white border-secondary">
                            <option value="1">Semester 1</option>
                            <option value="2">Semester 2</option>
                            <option value="3">Semester 3</option>
                            <option value="4" selected>Semester 4</option>
                            <option value="5">Semester 5</option>
                            <option value="6">Semester 6</option>
                            <option value="7">Semester 7</option>
                            <option value="8">Semester 8</option>
                            <option value="8-completed">Semester 8 (Completed / Passed Out)</option>
                        </select>
                    </div>
                    <div class="col-md-5">
                        <label class="form-label small text-muted mb-1">Semester Change Remark / Mark</label>
                        <input type="text" id="caSemChangeNote" class="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. Promoted to Even Sem / Sem 8 Completed" />
                    </div>
                    <div class="col-md-4 d-grid">
                        <button type="button" class="btn btn-sm btn-warning fw-bold" onclick="window.applyClassAdvisorSemChanges?.()">
                            <i class="fa-solid fa-check-double me-1"></i> Mark Semester Changes
                        </button>
                    </div>
                </div>
                <div class="d-flex flex-wrap align-items-center justify-content-between gap-2 mt-2 pt-2 border-top border-secondary">
                    <small class="text-muted">Sem 8 Completed Cleanup: select passed-out Sem 8 students and remove them from website &amp; database.</small>
                    <div class="d-flex flex-wrap gap-2">
                        <button type="button" class="btn btn-sm btn-outline-info fw-semibold" onclick="window.selectSem8CompletedStudents?.()">
                            <i class="fa-solid fa-user-graduate me-1"></i> Select Sem 8 Completed
                        </button>
                        <button type="button" id="caDeleteSelectedBtn" class="btn btn-sm btn-danger fw-bold" onclick="window.deleteSelectedClassAdvisorStudents?.()">
                            <i class="fa-solid fa-user-xmark me-1"></i> Delete Selected (DB &amp; Website Access)
                        </button>
                    </div>
                </div>
                <div id="caSemChangeAlert" class="alert d-none small py-2 mt-2 mb-0"></div>
            </div>

            <div class="table-responsive mb-3">
                <table class="table table-dark table-striped table-hover align-middle small">
                    <thead>
                        <tr>
                            <th style="width:36px;"><input type="checkbox" class="form-check-input" id="caSelectAllChk" title="Select all students" onchange="window.toggleCaSelectAllStudents?.(this.checked)" /></th>
                            <th>#</th>
                            <th>Roll No</th>
                            <th>Name</th>
                            <th>Class / Section</th>
                            <th>Semester &amp; Status</th>
                            <th>Personal Email</th>
                            <th>College Mail ID</th>
                            <th>Mobile</th>
                            <th>Parent Mobile 1</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody>${students.map((s, i) => {
                    const isSem8Completed = Number(s.semester) === 8 || /sem\s*8\s*completed|passed\s*out/i.test(String(s.semesterChangeNote || ''));
                    const sem8Badge = isSem8Completed
                        ? ` <span class="badge bg-info text-dark ms-1">Sem 8 / Passed Out</span>`
                        : '';
                    const semBadge = s.semesterMarked
                        ? `<span class="badge bg-success ms-1" title="${String(s.semesterChangeNote || '').replace(/"/g, '&quot;')}">Marked</span><div class="text-info" style="font-size:0.7rem;">${s.semesterChangeNote || ''}</div>`
                        : '';
                    const fullName = `${(s.firstName || '')} ${(s.lastName || '')}`.trim();
                    return `<tr class="${s.semesterMarked ? 'table-active' : ''}">
                            <td><input type="checkbox" class="form-check-input ca-student-chk" value="${s.id}" data-sem="${s.semester || ''}" data-sem8-completed="${isSem8Completed ? 'true' : 'false'}" data-roll="${String(s.registerNumber || '').replace(/"/g, '&quot;')}" data-name="${fullName.replace(/"/g, '&quot;')}" onchange="window.updateCaSelectedCount?.()" /></td>
                            <td class="text-muted">${i + 1}</td>
                            <td><code class="text-warning fw-bold">${s.registerNumber || '-'}</code></td>
                            <td><strong>${fullName}</strong></td>
                            <td><span class="badge bg-primary">${s.section ? (s.section.sectionName || '-') : '-'}</span></td>
                            <td class="text-center"><span class="fw-bold text-white">Sem ${s.semester || '-'}</span>${sem8Badge}${semBadge}</td>
                            <td><small>${s.email || '-'}</small></td>
                            <td><small>${s.collegeEmail || '-'}</small></td>
                            <td>${s.phone || '-'}</td>
                            <td>${s.parentPhone1 || '-'}</td>
                            <td>
                                <button class="btn btn-sm btn-outline-danger" onclick="window.deletePersistentStudent(${s.id})" title="Delete student"><i class="fa-solid fa-trash"></i></button>
                            </td>
                        </tr>`;
                }).join('')}</tbody>
                </table>
            </div>`}

            <div id="caPublishWidgetMount" class="mt-2"></div>
        `;
                window._caCurrentSection = section;
                window._caCurrentFaculty = faculty;
                window.renderPublishClassFilesWidget?.('caPublishWidgetMount', section, faculty, true);
                window.refreshClassAdvisorQuizBar?.(section);
            } catch (e) {
                body.innerHTML = '<div class="alert alert-danger">Error loading students from server.</div>';
            }
        };

        window.handleClassAdvisorAddStudent = async function (e, prefilledSection) {
            e.preventDefault();
            const roll = document.getElementById('caStdRoll').value.replace(/\D/g, '').slice(0, 12);
            if (!/^\d{12}$/.test(roll)) {
                alert('Register Number must be a 12-digit integer number.');
                return;
            }
            const firstName = document.getElementById('caStdFirstName').value.trim();
            const lastName = document.getElementById('caStdLastName').value.trim();
            const email = document.getElementById('caStdEmail').value.trim();
            const collegeEmail = document.getElementById('caStdCollegeEmail').value.trim();
            const phone = document.getElementById('caStdPhone').value.trim();
            const parentPhone1 = document.getElementById('caStdParent1').value.trim();
            const parentPhone2 = document.getElementById('caStdParent2').value.trim();
            const residentType = document.getElementById('caStdResidentType').value.trim();
            const hostelBlock = residentType === 'Hosteller' ? document.getElementById('caStdHostelBlock').value.trim() : null;
            const roomNumber = residentType === 'Hosteller' ? document.getElementById('caStdRoomNumber').value.trim() : null;
            const deptId = document.getElementById('caStdDept').value.trim();
            const courseId = document.getElementById('caStdCourse').value.trim();
            const secId = document.getElementById('caStdSection').value.trim();
            const semester = document.getElementById('caStdSemester').value;

            if (!collegeEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(collegeEmail)) {
                alert('College Mail ID is required and must be a valid email.');
                return;
            }

            const payload = {
                registerNumber: roll,
                firstName: firstName,
                lastName: lastName,
                email: email || collegeEmail,
                collegeEmail: collegeEmail,
                phone: phone,
                parentPhone1: parentPhone1,
                parentPhone2: parentPhone2 || null,
                residentType: residentType,
                hostelBlock: hostelBlock,
                roomNumber: roomNumber,
                semester: parseInt(semester),
                department: { name: deptId },
                course: { name: courseId },
                section: { sectionName: buildCanonicalStudentSection(courseId, deptId, secId, semester) }
            };

            try {
                const res = await apiFetch('/api/students', {
                    method: 'POST',
                    body: JSON.stringify(payload)
                });
                if (res.ok) {
                    showToast('Student Added', `${firstName} ${lastName} has been enrolled in ${prefilledSection}.`);
                    // Reload the view
                    const faculty = staffDirectory.find(s => s.classAdvisorFor === prefilledSection);
                    if (faculty) window.renderClassAdvisorStudents(prefilledSection, faculty);
                } else {
                    const errText = await res.text().catch(() => res.status);
                    alert('Failed to add student: ' + errText);
                }
            } catch (err) {
                console.error(err);
                alert('Error connecting to backend while adding student.');
            }
        };

        window.searchStudentInRoster = function () {
            const input = document.getElementById('rosterSearchRegNo');
            if (!input) return;
            const query = input.value.trim();
            if (!query) {
                alert("Please enter a Register Number to search.");
                return;
            }
            const rosterModalEl = document.getElementById('manageRosterModal');
            if (rosterModalEl) {
                const rosterModal = bootstrap.Modal.getInstance(rosterModalEl);
                if (rosterModal) rosterModal.hide();
            }
            openStudentDetailsModal(query);
        };

        window.openStudentDetailsModal = async function (searchQuery = '') {
            const body = document.getElementById('studentDetailsOnlyBody');
            if (!body) return;

            if (currentUserRole !== 'ADMIN' && currentUserRole !== 'FACULTY') {
                alert('Access denied. Only Admin and Faculty can view full student details here.');
                return;
            }

            const viewModal = new bootstrap.Modal(document.getElementById('studentDetailsOnlyModal'));
            viewModal.show();

            body.innerHTML = '<tr><td colspan="12" class="text-center text-muted">Loading student details...</td></tr>';

            try {
                const res = await apiFetch('/api/students');
                if (res.ok) {
                    let data = await res.json();
                    if (searchQuery) {
                        const queryLower = searchQuery.toLowerCase();
                        data = data.filter(s =>
                            (s.registerNumber && s.registerNumber.toLowerCase().includes(queryLower)) ||
                            (s.rollNumber && s.rollNumber.toLowerCase().includes(queryLower)) ||
                            _getStudentDisplayName(s).toLowerCase().includes(queryLower)
                        );
                    }
                    body.innerHTML = '';
                    data.forEach((s, i) => {
                        let username = s.registerNumber ? String(s.registerNumber).toLowerCase() : '-';
                        if (s.user && s.user.username) username = s.user.username;

                        let password = 'student123';
                        if (s.user && s.user.rawPassword) {
                            password = s.user.rawPassword;
                        } else if (s.phone && String(s.phone).length >= 4 && s.firstName) {
                            const phoneStr = String(s.phone).replace(/\D/g, '');
                            const last4 = phoneStr.length >= 4 ? phoneStr.slice(-4) : '0000';
                            password = s.firstName.split(' ')[0].toUpperCase() + last4;
                        }

                        const secDisplay = s.section ? (s.section.sectionName || s.section.name || s.section.id || s.section) : '-';

                        const tr = document.createElement('tr');
                        tr.innerHTML = `
                    <td><code class="text-warning fw-bold">${escapeHtml(s.registerNumber || '-')}</code></td>
                    <td>${escapeHtml(s.rollNumber || '-')}</td>
                    <td>${escapeHtml(_getStudentDisplayName(s))}</td>
                    <td><span class="badge bg-secondary">${escapeHtml(secDisplay)}</span></td>
                    <td><small>${escapeHtml(s.email || '-')}</small></td>
                    <td><small>${escapeHtml(s.collegeEmail || '-')}</small></td>
                    <td>${escapeHtml(s.phone || '-')}</td>
                    <td>${escapeHtml(s.parentPhone1 || '-')}</td>
                    <td>${escapeHtml(s.parentPhone2 || '-')}</td>
                    <td><code>${escapeHtml(username || '-')}</code></td>
                    <td>${currentUserRole === 'ADMIN' ? `<code class="text-warning">${escapeHtml(password)}</code>` : '<span class="badge bg-secondary">Hidden</span>'}</td>
                    <td>
                        <button class="btn btn-sm btn-outline-warning me-1" onclick="window.editPersistentStudent(${s.id || `'${s.registerNumber}'`})" title="Edit"><i class="fa-solid fa-pen"></i></button>
                        <button class="btn btn-sm btn-outline-danger" onclick="window.deletePersistentStudent(${s.id || `'${s.registerNumber}'`})" title="Delete"><i class="fa-solid fa-trash"></i></button>
                    </td>
                `;
                        body.appendChild(tr);
                    });
                    if (data.length === 0) {
                        body.innerHTML = '<tr><td colspan="12" class="text-center text-muted">No students found.</td></tr>';
                    }
                } else {
                    body.innerHTML = '<tr><td colspan="12" class="text-center text-danger">Failed to fetch students.</td></tr>';
                }
            } catch (err) {
                body.innerHTML = '<tr><td colspan="11" class="text-center text-danger">Error connecting to server.</td></tr>';
            }
        };

        function openAddStudentFromDetails() {
            // Hide the details modal and open the add student modal
            const viewModalEl = document.getElementById('studentDetailsOnlyModal');
            const viewModal = bootstrap.Modal.getInstance(viewModalEl);
            if (viewModal) viewModal.hide();

            // Open the manage roster modal and switch to the add student tab
            const rosterModal = new bootstrap.Modal(document.getElementById('manageRosterModal'));
            rosterModal.show();

            // Switch to Add Student tab automatically
            setTimeout(() => {
                const addStudentTab = document.querySelector('button[data-bs-target="#tabAddStudent"]');
                if (addStudentTab) {
                    new bootstrap.Tab(addStudentTab).show();
                }
            }, 200);
        }

        function removeStudentDetails(idx) {
            if (!confirm('Are you sure you want to permanently delete this student?')) return;
            const removed = studentsRoster.splice(idx, 1)[0];
            localStorage.setItem(STUDENT_STORAGE_KEY, JSON.stringify(studentsRoster));
            showToast('Student Removed', `Student ${removed.name} has been deleted.`);
            openStudentDetailsModal(); // Refresh the list
            if (document.getElementById('manageRosterModal').classList.contains('show')) {
                renderStudentsRoster(); // Refresh roster if open
            }
        }

        window.openAddStudentDirectly = function () {
            const studentsModalEl = document.getElementById('manageStudentsModal');
            if (!studentsModalEl) return;
            const studentsModal = bootstrap.Modal.getOrCreateInstance(studentsModalEl);
            studentsModal.show();
            window.openManageStudentsModal?.();
        }

        window.renderFacultyDetailsView = async function () {
            if (currentUserRole !== 'FACULTY' && currentUserRole !== 'ADMIN') return;

            const body = document.getElementById('facultyDetailsBody');
            if (body) {
                body.innerHTML = '<tr><td colSpan="5" class="text-center text-muted py-4"><span class="spinner-border spinner-border-sm me-2"></span>Loading faculty data...</td></tr>';

                try {
                    const token = localStorage.getItem('jwt_token') || '';
                    const headers = token ? { 'Authorization': 'Bearer ' + token } : {};
                    const res = await fetch('/api/teachers', { headers });
                    if (res.ok) {
                        const facultyList = await res.json();
                        const myUsername = String(localStorage.getItem('sece_logged_in_user') || '').toLowerCase();

                        body.innerHTML = facultyList.map((f, i) => {
                            const username = f.user ? f.user.username : '';
                            const canEdit = (username.toLowerCase() === myUsername);
                            const deptName = f.department ? f.department.name : '-';
                            const collegeEmail = f.collegeEmail || (f.user ? (f.user.email || '') : '');
                            const fId = f.id;
                            const userId = f.user ? f.user.id : 'null';

                            return `<tr>
                        <td>${_getFacultyDisplayName(f)}${f.designation ? ` <small class="text-muted">(${escapeHtml(f.designation)})</small>` : ''}</td>
                        <td>${deptName}</td>
                        <td><code>${username || '-'}</code></td>
                        <td><input type="email" id="fac_c_email_${fId}" class="form-control form-control-sm bg-dark text-white border-secondary" value="${collegeEmail}" placeholder="name@sece.ac.in" ${canEdit ? '' : 'disabled'}></td>
                        <td>${canEdit ? `<button class="btn btn-sm btn-success" onclick="saveFacultyEmailsBackend(${userId}, ${fId})">Save</button>` : '<span class="badge bg-secondary">View Only</span>'}</td>
                    </tr>`;
                        }).join('');
                    } else {
                        body.innerHTML = '<tr><td colSpan="5" class="text-center text-danger py-4">Failed to load faculty details.</td></tr>';
                    }
                } catch (e) {
                    body.innerHTML = '<tr><td colSpan="5" class="text-center text-danger py-4">Error connecting to server.</td></tr>';
                }
            }

            const credentialsPanel = document.getElementById('adminCredentialsPanel');
            if (credentialsPanel) credentialsPanel.classList.toggle('d-none', currentUserRole !== 'ADMIN');
        }

        window.saveFacultyEmailsBackend = async function (userId, teacherId) {
            if (currentUserRole !== 'FACULTY' && currentUserRole !== 'ADMIN') {
                alert('Unauthorized.');
                return;
            }

            const cEl = document.getElementById(`fac_c_email_${teacherId}`);
            const collegeEmail = cEl ? cEl.value.trim().toLowerCase() : '';

            const emailRe = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
            if (!emailRe.test(collegeEmail)) {
                alert('College Mail ID is compulsory and must be a valid email address.');
                return;
            }

            try {
                const token = localStorage.getItem('jwt_token') || '';
                const headers = {
                    'Authorization': 'Bearer ' + token,
                    'Content-Type': 'application/json'
                };

                const getRes = await fetch(`/api/teachers/${teacherId}`, { headers });
                if (!getRes.ok) {
                    alert('Failed to retrieve teacher for update');
                    return;
                }
                const teacherData = await getRes.json();
                teacherData.collegeEmail = collegeEmail;

                const res = await fetch(`/api/teachers/${teacherId}`, {
                    method: 'PUT',
                    headers: headers,
                    body: JSON.stringify(teacherData)
                });

                if (res.ok) {
                    showToast('Faculty Details Saved', 'Your college email was saved successfully.');
                    window.renderFacultyDetailsView();
                } else {
                    const err = await res.text();
                    alert('Failed to update college email: ' + err);
                }
            } catch (e) {
                alert('Error updating college email: ' + e);
            }
        }

        async function openStudentProfileModal() {
            if (currentUserRole !== 'ADMIN' && currentUserRole !== 'FACULTY' && currentUserRole !== 'STUDENT') { return; }

            if (currentUserRole !== 'STUDENT') { alert('This profile is available only to Student accounts.'); return; }

            const body = document.getElementById('studentProfileBody');
            if (!body) return;

            // Unconditionally fetch from API to get the most updated admin details
            let s = null;
            let username = localStorage.getItem('sece_logged_in_user');
            let userInfo = null;
            try {
                userInfo = JSON.parse(localStorage.getItem('user_info'));
                if (userInfo && userInfo.username) username = userInfo.username;
            } catch (e) { }

            try {
                body.innerHTML = '<div class="text-center py-2"><div class="spinner-border text-success" role="status"></div></div>';
                const fetchFn = (typeof apiFetch === 'function') ? apiFetch : fetch;
                let backendStudent = null;
                try {
                    const meRes = await fetchFn('/api/students/me');
                    if (meRes && meRes.ok) {
                        backendStudent = await meRes.json();
                    }
                } catch (_) { }
                if (!backendStudent) {
                    const res = await fetchFn('/api/students');
                    if (res.ok) {
                        const data = await res.json();
                        backendStudent = data.find(st =>
                            (userInfo && userInfo.id && st.user && st.user.id === userInfo.id) ||
                            (st.user && st.user.username && String(st.user.username).toLowerCase() === String(username || '').toLowerCase()) ||
                            (st.registerNumber && String(st.registerNumber).toLowerCase() === String(username || '').toLowerCase())
                        );
                    }
                }
                if (backendStudent) {
                    const displayName = _getStudentDisplayName(backendStudent);
                    const freshUsername = (backendStudent.user && backendStudent.user.username)
                        ? backendStudent.user.username
                        : (backendStudent.registerNumber ? String(backendStudent.registerNumber).toLowerCase() : username);
                    if (freshUsername) {
                        localStorage.setItem('sece_logged_in_user', freshUsername);
                        if (userInfo) {
                            userInfo.username = freshUsername;
                            userInfo.name = displayName !== '-' ? displayName : (userInfo.name || freshUsername);
                            localStorage.setItem('user_info', JSON.stringify(userInfo));
                        }
                    }
                    s = {
                        id: backendStudent.id,
                        firstName: backendStudent.firstName || '',
                        lastName: backendStudent.lastName || '',
                        rollNumber: backendStudent.rollNumber || '',
                        roll: backendStudent.registerNumber || '',
                        registerNumber: backendStudent.registerNumber || '',
                        name: displayName,
                        dept: backendStudent.department ? (backendStudent.department.name || backendStudent.department.code || '') : '',
                        sec: backendStudent.section ? (backendStudent.section.sectionName || backendStudent.section.name || backendStudent.section.id) : (backendStudent.sec || ''),
                        email: backendStudent.email || '',
                        collegeEmail: backendStudent.collegeEmail || '',
                        phone: backendStudent.phone || '',
                        parentPhone1: backendStudent.parentPhone1 || '',
                        parentPhone2: backendStudent.parentPhone2 || '',
                        semester: backendStudent.semester || '',
                        residentType: backendStudent.residentType || '',
                        roomNumber: backendStudent.roomNumber || '',
                        hostelBlock: backendStudent.hostelBlock || '',
                        username: freshUsername,
                        rawPassword: backendStudent.user ? backendStudent.user.rawPassword : ''
                    };
                }
            } catch (e) {
                console.error('Error fetching student profile from backend:', e);
            }

            if (!s) {
                s = currentStudentRecord();
            }

            if (!s) {
                body.innerHTML = '<div class="alert alert-warning">Your enrolled student record could not be found.</div>';
            } else {
                const computedUsername = s.username || (s.roll ? String(s.roll).toLowerCase() : '-');
                const password = s.rawPassword || getStoredPassword(computedUsername) || 'student123';
                body.innerHTML = `
            <div class="row g-2 small">
                <div class="col-6"><strong>Name:</strong><br>${escapeHtml(s.name || '-')}</div>
                <div class="col-6"><strong>Roll Number:</strong><br>${escapeHtml(s.rollNumber || '-')}</div>
                <div class="col-6"><strong>Register Number:</strong><br><code>${escapeHtml(s.registerNumber || s.roll || '-')}</code></div>
                <div class="col-6"><strong>Department:</strong><br>${escapeHtml(s.dept || '-')}</div>
                <div class="col-6"><strong>Section:</strong><br>${escapeHtml(s.sec || '-')}</div>
                <div class="col-6"><strong>Semester:</strong><br>${escapeHtml(s.semester || '-')}</div>
                <div class="col-6"><strong>Personal Email:</strong><br>${escapeHtml(s.email || '-')}</div>
                <div class="col-6"><strong>College Email:</strong><br>${escapeHtml(s.collegeEmail || '-')}</div>
                <div class="col-12"><strong>My Mobile:</strong><br>${escapeHtml(s.phone || '-')}</div>
                <div class="col-6"><strong>Parent Mobile 1:</strong><br>${escapeHtml(s.parentPhone1 || '-')}</div>
                <div class="col-6"><strong>Parent Mobile 2:</strong><br>${escapeHtml(s.parentPhone2 || '-')}</div>
                <div class="col-6"><strong>Resident Type:</strong><br>${escapeHtml(s.residentType || 'Day Scholar')}</div>
                <div class="col-6"><strong>Room / Block:</strong><br>${escapeHtml(s.roomNumber ? s.roomNumber + ' / ' + (s.hostelBlock || '') : '-')}</div>
                <div class="col-6"><strong>Username:</strong><br><code>${escapeHtml(computedUsername)}</code></div>
                <div class="col-6"><strong>Password:</strong><br><code class="text-warning">${escapeHtml(password)}</code></div>
            </div>`;
            }
            new bootstrap.Modal(document.getElementById('studentProfileModal')).show();
        }

        window.updateMyStudentProfile = async function (event, id) {
            event.preventDefault();
            const alertBox = document.getElementById('studentProfileAlert');
            alertBox.classList.add('d-none');

            const payload = {
                firstName: document.getElementById('spFirstName').value,
                lastName: document.getElementById('spLastName').value,
                email: document.getElementById('spEmail').value,
                collegeEmail: document.getElementById('spCollegeEmail').value,
                phone: document.getElementById('spPhone').value,
                parentPhone1: document.getElementById('spParentPhone1').value,
                parentPhone2: document.getElementById('spParentPhone2').value,
                semester: document.getElementById('spSemester').value,
            };

            try {
                const res = await apiFetch(`/api/students/${id}`, {
                    method: 'PUT',
                    body: JSON.stringify(payload)
                });
                if (res.ok) {
                    alertBox.className = 'alert alert-success small py-2';
                    alertBox.innerText = 'Details updated successfully!';
                    showToast('Success', 'Your student profile has been updated.');
                } else {
                    alertBox.className = 'alert alert-danger small py-2';
                    alertBox.innerText = 'Failed to update details.';
                }
            } catch (err) {
                alertBox.className = 'alert alert-danger small py-2';
                alertBox.innerText = 'Error connecting to server.';
            }
        }

        function getEffectiveRole() {
            const normalizeRole = value => String(value || '').replace(/^ROLE_/i, '').toUpperCase();
            if (currentUserRole) return normalizeRole(currentUserRole);
            const legacyRole = localStorage.getItem('sece_logged_in_role');
            if (legacyRole) return normalizeRole(legacyRole);
            try {
                const userInfo = JSON.parse(localStorage.getItem('user_info') || '{}');
                if (userInfo && userInfo.role) {
                    return normalizeRole(userInfo.role);
                }
            } catch (e) { }
            return '';
        }

        // =========================
        // ADMIN SUBJECT / CLASS / VENUE RESOURCES
        // =========================
        function adminOnly() {
            const effectiveRole = getEffectiveRole();
            if (effectiveRole !== 'ADMIN') {
                alert('Access denied. Only Admin can manage subjects, classes and venues.');
                return false;
            }
            // Keep currentUserRole in sync
            if (!currentUserRole && effectiveRole === 'ADMIN') {
                currentUserRole = effectiveRole;
            }
            return true;
        }

        function loadAdminResources() {
            try {
                const saved = JSON.parse(localStorage.getItem(RESOURCES_STORAGE_KEY) || 'null');
                return saved && typeof saved === 'object' ? saved : { subjects: [], venues: [] };
            } catch (_) { return { subjects: [], venues: [] }; }
        }
        let adminResources = loadAdminResources();
        function saveAdminResources() {
            localStorage.setItem(RESOURCES_STORAGE_KEY, JSON.stringify(adminResources));
            if (typeof window.invalidateTtSuggestionCatalog === 'function') window.invalidateTtSuggestionCatalog(true);
        }

        function mergeCustomSubjectsIntoCourseList() {
            adminResources.subjects.forEach(s => {
                if (!courseReferenceList.some(c => c.short === s.short)) {
                    courseReferenceList.push({
                        short: s.short, code: `${s.code} ${s.title}`, faculty: s.faculty,
                        venue: s.venue || 'Not Assigned', cat: s.category || 'PC', credits: '-', hrs: '-'
                    });
                }
            });
        }

        function renderAdminResourcesUI() {
            mergeCustomSubjectsIntoCourseList();
            const subList = document.getElementById('adminSubjectsList');
            const venueList = document.getElementById('adminVenuesList');
            const classList = document.getElementById('adminClassesList');

            if (subList) {
                // All built-in TT subjects (editable via override, deletable)
                const builtInDefaults = [
                    { code: 'SE', title: 'Software Engineering', faculty: 'Dr.S.K.Harikarthick', venue: 'SF 04' },
                    { code: 'JAVA', title: 'Java Programming', faculty: 'Mr.M.Karthickraja', venue: 'SF 04' },
                    { code: 'AIML', title: 'Artificial Intelligence & ML', faculty: 'Dr.N.Saranya', venue: 'SF 04' },
                    { code: 'DM', title: 'Discrete Mathematics', faculty: 'Dr.N.Murugavelli', venue: 'SF 04' },
                    { code: 'DAA', title: 'Design & Analysis of Algorithms', faculty: 'Mr.R.Karthick', venue: 'SF 04' },
                    { code: 'DBMS', title: 'Database Management Systems', faculty: 'Ms.E.Saranya', venue: 'SF 04' },
                    { code: 'UHV', title: 'Universal Human Values', faculty: 'Dr.M.P.Sindhu', venue: 'SF 04' },
                    { code: 'COE', title: 'Center of Excellence', faculty: 'Domain Experts', venue: 'COE Lab' },
                    { code: 'SS', title: 'Soft Skills', faculty: 'Placement Team', venue: 'SF 04' },
                    { code: 'ALT', title: 'Advanced Logical Thinking', faculty: 'Placement Team', venue: 'SF 05' },
                    { code: 'LIB', title: 'Library Hour', faculty: '-', venue: 'Library' },
                    { code: 'TWM', title: 'Tutor Ward Meeting', faculty: 'Class Advisor', venue: 'SF 04' },
                    { code: 'AIML LAB', title: 'AIML Laboratory', faculty: 'Dr.N.Saranya / Dr.M.Praveen', venue: 'Intel AI Lab' },
                    { code: 'JAVA LAB', title: 'Java Programming Laboratory', faculty: 'Mr.M.Karthickraja / Mr.B.Saravanan', venue: 'Full Stack Lab' },
                    { code: 'SE LAB', title: 'Software Engineering Laboratory', faculty: 'Dr.S.K.Harikarthick / Mr.P.Arunprakash', venue: 'Intel AI Lab' },
                    { code: 'DAA LAB', title: 'Design & Analysis Lab', faculty: 'Mr.R.Karthick / Ms.Rajeswari', venue: 'Full Stack Lab' },
                    { code: 'DBMS LAB', title: 'Database Management Lab', faculty: 'Ms.E.Saranya / Dr.K.Suresh kumar', venue: 'Cloud & DevOps Lab' },
                ];

                // Merge courseReferenceList
                courseReferenceList.forEach(c => {
                    const code = c.short || (c.code || '').split(' ')[0];
                    if (!builtInDefaults.some(b => b.code.toUpperCase() === code.toUpperCase())) {
                        builtInDefaults.push({ code, title: c.code || '', faculty: c.faculty || '-', venue: c.venue || '-' });
                    }
                });

                // Load any built-in overrides saved by admin
                let builtInOverrides = {};
                let hiddenBuiltIns = [];
                try {
                    builtInOverrides = JSON.parse(localStorage.getItem('sece_builtin_subject_overrides') || '{}');
                    hiddenBuiltIns = JSON.parse(localStorage.getItem('sece_hidden_builtin_subjects') || '[]');
                } catch (e) { }

                // Custom rows (fully editable + removable)
                const customRows = adminResources.subjects.map((s, i) =>
                    `<tr style="background:rgba(13,202,240,0.08)">
                <td><span class="badge bg-info text-dark">${s.code}</span></td>
                <td class="fw-bold">${s.title}</td>
                <td class="small">${s.faculty || '-'}</td>
                <td class="small text-success">${s.venue || '-'}</td>
                <td class="text-center">
                    <div class="d-flex gap-1 justify-content-center">
                        <span class="badge bg-success" style="font-size:0.65rem">Custom</span>
                        <button class="btn btn-sm btn-outline-warning py-0 px-1" onclick="editAdminSubject('custom',${i})" title="Edit Subject">
                            <i class="fa-solid fa-pen"></i>
                        </button>
                        <button class="btn btn-sm btn-outline-danger py-0 px-1" onclick="deleteAdminSubject('custom',${i})" title="Delete Subject">
                            <i class="fa-solid fa-trash-can"></i>
                        </button>
                    </div>
                </td>
            </tr>`
                ).join('');

                // Built-in rows (editable with override, deletable/hideable)
                const builtInRows = builtInDefaults
                    .filter(s => !hiddenBuiltIns.includes(s.code))
                    .map((s, i) => {
                        const ov = builtInOverrides[s.code] || {};
                        const code = ov.code || s.code;
                        const title = ov.title || s.title;
                        const faculty = ov.faculty || s.faculty;
                        const venue = ov.venue || s.venue;
                        const isEdited = !!builtInOverrides[s.code];
                        return `<tr>
                    <td><span class="badge ${isEdited ? 'bg-warning text-dark' : 'bg-secondary'}">${code}</span></td>
                    <td>${title}${isEdited ? ' <span class="badge bg-warning text-dark ms-1" style="font-size:0.6rem">Edited</span>' : ''}</td>
                    <td class="text-muted small">${faculty}</td>
                    <td class="text-muted small">${venue}</td>
                    <td class="text-center">
                        <div class="d-flex gap-1 justify-content-center">
                            <button class="btn btn-sm btn-outline-warning py-0 px-1" onclick="editAdminSubject('builtin','${s.code}')" title="Edit Subject">
                                <i class="fa-solid fa-pen"></i>
                            </button>
                            <button class="btn btn-sm btn-outline-danger py-0 px-1" onclick="deleteAdminSubject('builtin','${s.code}')" title="Hide Subject">
                                <i class="fa-solid fa-trash-can"></i>
                            </button>
                        </div>
                    </td>
                </tr>`;
                    }).join('');

                subList.innerHTML = (customRows + builtInRows) ||
                    '<tr><td colspan="5" class="text-muted text-center py-3">No subjects found.</td></tr>';
            }

            if (venueList) {
                const { customList, builtInList } = _getAdminEnrolledVenuesList();

                if (currentUserRole === 'ADMIN' && !window._customVenuesSyncedToBackend && typeof apiFetch === 'function' && localStorage.getItem('jwt_token') && customList.length > 0) {
                    window._customVenuesSyncedToBackend = true;
                    apiFetch('/api/operations/custom-venues').then(r => r && r.ok ? r.json() : []).then(existing => {
                        const existingNames = new Set((existing || []).map(v => String(v.name || '').trim().toLowerCase()));
                        customList.forEach(cv => {
                            if (cv.name && !existingNames.has(cv.name.toLowerCase())) {
                                apiFetch('/api/operations/custom-venues', {
                                    method: 'POST',
                                    body: JSON.stringify({ name: cv.name, venueType: cv.type, block: cv.block, capacity: cv.capacity })
                                }).catch(() => {});
                            }
                        });
                    }).catch(() => {});
                }

                // Load venue overrides for Edited badge
                let builtInVenueOverrides = {};
                try {
                    builtInVenueOverrides = JSON.parse(localStorage.getItem('sece_builtin_venue_overrides') || '{}');
                } catch (e) { }

                const customRows = adminResources.venues.map((v, i) =>
                    `<div class="list-group-item bg-dark text-white border-secondary d-flex justify-content-between align-items-center" style="background:rgba(13,202,240,0.05) !important;">
                <span>
                    <strong>${v.name || v}</strong> 
                    <small class="text-muted">${v.type || ''} ${v.block ? '— Block ' + v.block : ''}${v.capacity ? ' — Capacity ' + v.capacity : ''}</small>
                </span>
                <div class="d-flex gap-1 align-items-center">
                    <span class="badge bg-success me-1">Custom</span>
                    <button class="btn btn-sm btn-outline-warning py-0 px-1" onclick="editAdminVenue('custom', ${i})" title="Edit Venue"><i class="fa-solid fa-pen"></i></button>
                    <button class="btn btn-sm btn-outline-danger py-0 px-1" onclick="deleteAdminVenue('custom', ${i})" title="Delete Venue"><i class="fa-solid fa-trash-can"></i></button>
                </div>
            </div>`
                ).join('');

                const builtInRows = builtInList
                    .map(v => {
                        const name = v.name;
                        const type = v.type;
                        const block = v.block;
                        const capacity = v.capacity;
                        const isEdited = !!builtInVenueOverrides[v.name];

                        return `<div class="list-group-item bg-dark text-white border-secondary d-flex justify-content-between align-items-center">
                    <span>
                        <strong>${name}</strong>
                        <small class="text-muted ms-2">${type || ''} ${block ? '— Block ' + block : ''}${capacity ? ' — Capacity ' + capacity : ''}</small>
                        ${isEdited ? '<span class="badge bg-warning text-dark ms-2" style="font-size:0.6rem">Edited</span>' : ''}
                    </span>
                    <div class="d-flex gap-1 align-items-center">
                        <button class="btn btn-sm btn-outline-warning py-0 px-1" onclick="editAdminVenue('builtin', '${v.name}')" title="Edit Venue"><i class="fa-solid fa-pen"></i></button>
                        <button class="btn btn-sm btn-outline-danger py-0 px-1" onclick="deleteAdminVenue('builtin', '${v.name}')" title="Hide Venue"><i class="fa-solid fa-trash-can"></i></button>
                    </div>
                </div>`;
                    }).join('');

                venueList.innerHTML = (customRows + builtInRows) || '<div class="list-group-item bg-dark text-muted border-secondary">No venues found.</div>';
            }
            if (classList) {
                classList.innerHTML = activeSections.length ? activeSections.map((s, i) =>
                    `<div class="list-group-item bg-dark text-white border-secondary d-flex justify-content-between align-items-center">
                <span><strong>${s.name}</strong> <small class="text-muted">(${s.dept}) – ${s.classroom}${s.block ? ' – Block ' + s.block : ''}</small></span>
                <button class="btn btn-sm btn-outline-danger" onclick="removeSection(${i})">Remove</button>
            </div>`
                ).join('') : '<div class="list-group-item bg-dark text-muted border-secondary">No classes.</div>';
            }
            const resourceBtn = document.getElementById('manageResourcesBtn');
            if (resourceBtn) resourceBtn.style.display = currentUserRole === 'ADMIN' ? 'inline-flex' : 'none';
            const manageVenuesBtn = document.getElementById('manageVenuesBtn');
            if (manageVenuesBtn) manageVenuesBtn.style.display = currentUserRole === 'ADMIN' ? 'inline-flex' : 'none';
        }

        function handleAddSubject(e) {
            e.preventDefault();
            if (!adminOnly()) return;
            const code = document.getElementById('newSubjectCode').value.trim().toUpperCase();
            const short = code; // Using code as short identifier since the separate short name field was removed
            const title = document.getElementById('newSubjectTitle').value.trim();
            const faculty = document.getElementById('newSubjectFaculty').value.trim();
            const venue = document.getElementById('newSubjectVenue').value.trim();
            const category = 'cat-theory'; // default to theory since the dropdown was removed

            if (adminResources.subjects.some(s => s.code === code) || courseReferenceList.some(s => s.code === code || s.short === short)) {
                alert('That subject code already exists.');
                return;
            }
            adminResources.subjects.push({ short, code, title, faculty, category, venue });
            saveAdminResources();
            mergeCustomSubjectsIntoCourseList();
            renderAdminResourcesUI();
            renderCourseRefTable();
            populateEditSubjectSelect();
            document.getElementById('addSubjectForm').reset();
            showToast('Subject Added', `${short} - ${title} is now available in Edit Period.`);
        }


        window.editAdminSubject = function (type, id) {
            if (!adminOnly()) return;

            // Find the subject
            let subject = null;
            let originalCode = null;
            if (type === 'custom') {
                subject = adminResources.subjects[id];
                originalCode = subject.code;
            } else {
                originalCode = id;
                let overrides = {};
                try { overrides = JSON.parse(localStorage.getItem('sece_builtin_subject_overrides') || '{}'); } catch (e) { }
                subject = overrides[id];
                if (!subject) {
                    // Need to find it from built-in defaults if not overridden yet. We can grab it from courseReferenceList
                    subject = courseReferenceList.find(c => c.short === id || (c.code || '').startsWith(id));
                    if (!subject) {
                        // Hardcoded fallback for known built-ins if not in courseReferenceList
                        const known = {
                            'SE': { code: 'SE', title: 'Software Engineering', faculty: 'Dr.S.K.Harikarthick', venue: 'SF 04' },
                            'JAVA': { code: 'JAVA', title: 'Java Programming', faculty: 'Mr.M.Karthickraja', venue: 'SF 04' },
                            'AIML': { code: 'AIML', title: 'Artificial Intelligence & ML', faculty: 'Dr.N.Saranya', venue: 'SF 04' },
                            'DM': { code: 'DM', title: 'Discrete Mathematics', faculty: 'Dr.N.Murugavelli', venue: 'SF 04' },
                            'DAA': { code: 'DAA', title: 'Design & Analysis of Algorithms', faculty: 'Mr.R.Karthick', venue: 'SF 04' },
                            'DBMS': { code: 'DBMS', title: 'Database Management Systems', faculty: 'Ms.E.Saranya', venue: 'SF 04' },
                            'UHV': { code: 'UHV', title: 'Universal Human Values', faculty: 'Dr.M.P.Sindhu', venue: 'SF 04' },
                            'COE': { code: 'COE', title: 'Center of Excellence', faculty: 'Domain Experts', venue: 'COE Lab' },
                            'SS': { code: 'SS', title: 'Soft Skills', faculty: 'Placement Team', venue: 'SF 04' },
                            'ALT': { code: 'ALT', title: 'Advanced Logical Thinking', faculty: 'Placement Team', venue: 'SF 05' },
                            'LIB': { code: 'LIB', title: 'Library Hour', faculty: '-', venue: 'Library' },
                            'TWM': { code: 'TWM', title: 'Tutor Ward Meeting', faculty: 'Class Advisor', venue: 'SF 04' },
                            'AIML LAB': { code: 'AIML LAB', title: 'AIML Laboratory', faculty: 'Dr.N.Saranya / Dr.M.Praveen', venue: 'Intel AI Lab' },
                            'JAVA LAB': { code: 'JAVA LAB', title: 'Java Programming Laboratory', faculty: 'Mr.M.Karthickraja / Mr.B.Saravanan', venue: 'Full Stack Lab' },
                            'SE LAB': { code: 'SE LAB', title: 'Software Engineering Laboratory', faculty: 'Dr.S.K.Harikarthick / Mr.P.Arunprakash', venue: 'Intel AI Lab' },
                            'DAA LAB': { code: 'DAA LAB', title: 'Design & Analysis Lab', faculty: 'Mr.R.Karthick / Ms.Rajeswari', venue: 'Full Stack Lab' },
                            'DBMS LAB': { code: 'DBMS LAB', title: 'Database Management Lab', faculty: 'Ms.E.Saranya / Dr.K.Suresh kumar', venue: 'Cloud & DevOps Lab' }
                        };
                        subject = known[id] || { code: id, title: id, faculty: '-', venue: '-' };
                    } else {
                        subject = { code: originalCode, title: subject.code, faculty: subject.faculty, venue: subject.venue };
                    }
                }
            }

            if (!subject) return;

            let modal = document.getElementById('editSubjectModalDynamic');
            if (!modal) {
                document.body.insertAdjacentHTML('beforeend', `
            <div class="modal fade" id="editSubjectModalDynamic" tabindex="-1">
                <div class="modal-dialog modal-dialog-centered">
                    <div class="modal-content bg-dark text-white border-secondary">
                        <div class="modal-header border-secondary">
                            <h5 class="modal-title text-info"><i class="fa-solid fa-pen me-2"></i> Edit Subject</h5>
                            <button type="button" class="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                        </div>
                        <div class="modal-body">
                            <form id="dynamicEditSubjectForm">
                                <input type="hidden" id="editSubjectOriginalCode">
                                <input type="hidden" id="editSubjectType">
                                <input type="hidden" id="editSubjectCustomIndex">
                                <div class="mb-2">
                                    <label class="form-label small">Subject Code (Cannot change for Built-in)</label>
                                    <input type="text" id="editSubjectCode" class="form-control form-control-sm bg-dark text-white border-secondary" required>
                                </div>
                                <div class="mb-2">
                                    <label class="form-label small">Subject Name</label>
                                    <input type="text" id="editSubjectTitle" class="form-control form-control-sm bg-dark text-white border-secondary" required>
                                </div>
                                <div class="mb-2">
                                    <label class="form-label small">Faculty incharge</label>
                                    <input type="text" id="editSubjectFaculty" class="form-control form-control-sm bg-dark text-white border-secondary" required>
                                </div>
                                <div class="mb-3">
                                    <label class="form-label small">Venue</label>
                                    <input type="text" id="editSubjectVenue" class="form-control form-control-sm bg-dark text-white border-secondary">
                                </div>
                                <div class="text-end">
                                    <button type="button" class="btn btn-sm btn-secondary" data-bs-dismiss="modal">Cancel</button>
                                    <button type="submit" class="btn btn-sm btn-success">Save Changes</button>
                                </div>
                            </form>
                        </div>
                    </div>
                </div>
            </div>
        `);

                document.getElementById('dynamicEditSubjectForm').addEventListener('submit', function (e) {
                    e.preventDefault();
                    const origCode = document.getElementById('editSubjectOriginalCode').value;
                    const t = document.getElementById('editSubjectType').value;
                    const customIdx = document.getElementById('editSubjectCustomIndex').value;

                    const code = document.getElementById('editSubjectCode').value.trim().toUpperCase();
                    const title = document.getElementById('editSubjectTitle').value.trim();
                    const faculty = document.getElementById('editSubjectFaculty').value.trim();
                    const venue = document.getElementById('editSubjectVenue').value.trim();

                    if (t === 'custom') {
                        adminResources.subjects[customIdx] = { ...adminResources.subjects[customIdx], code, short: code, title, faculty, venue };
                        saveAdminResources();
                        // Also update courseReferenceList
                        const refIdx = courseReferenceList.findIndex(c => c.short === origCode);
                        if (refIdx >= 0) {
                            courseReferenceList[refIdx] = { ...courseReferenceList[refIdx], short: code, code: `${code} ${title}`, faculty, venue };
                        }
                    } else {
                        let overrides = {};
                        try { overrides = JSON.parse(localStorage.getItem('sece_builtin_subject_overrides') || '{}'); } catch (e) { }
                        overrides[origCode] = { code, title, faculty, venue };
                        localStorage.setItem('sece_builtin_subject_overrides', JSON.stringify(overrides));
                    }

                    bootstrap.Modal.getInstance(document.getElementById('editSubjectModalDynamic')).hide();
                    renderAdminResourcesUI();
                    renderCourseRefTable();
                    populateEditSubjectSelect();
                    if (window.renderFacultyPersonalTT) window.renderFacultyPersonalTT();
                    showToast('Subject Updated', `${code} has been updated.`);
                });
            }

            document.getElementById('editSubjectOriginalCode').value = originalCode;
            document.getElementById('editSubjectType').value = type;
            document.getElementById('editSubjectCustomIndex').value = id;

            const codeInput = document.getElementById('editSubjectCode');
            codeInput.value = subject.code || originalCode;
            codeInput.disabled = (type === 'builtin');

            document.getElementById('editSubjectTitle').value = subject.title || '';
            document.getElementById('editSubjectFaculty').value = subject.faculty || '';
            document.getElementById('editSubjectVenue').value = subject.venue || '';

            new bootstrap.Modal(document.getElementById('editSubjectModalDynamic')).show();
        };

        window.deleteAdminSubject = function (type, id) {
            if (!adminOnly()) return;

            if (type === 'custom') {
                if (!confirm('Are you sure you want to delete this custom subject?')) return;
                const removed = adminResources.subjects.splice(id, 1)[0];
                saveAdminResources();

                // Remove from course reference list
                const ci = courseReferenceList.findIndex(c => c.short === removed.short);
                if (ci >= 0) courseReferenceList.splice(ci, 1);

                renderAdminResourcesUI();
                renderCourseRefTable();
                populateEditSubjectSelect();
                showToast('Subject Deleted', `Custom subject removed.`);
            } else {
                if (!confirm('Are you sure you want to hide this built-in subject? It will not appear in the View Subjects list but will still function in the timetable.')) return;
                let hidden = [];
                try { hidden = JSON.parse(localStorage.getItem('sece_hidden_builtin_subjects') || '[]'); } catch (e) { }
                if (!hidden.includes(id)) {
                    hidden.push(id);
                    localStorage.setItem('sece_hidden_builtin_subjects', JSON.stringify(hidden));
                }
                renderAdminResourcesUI();
                showToast('Subject Hidden', `Built-in subject hidden from list.`);
            }
        };

        window.editAdminVenue = function (type, id) {
            if (!adminOnly()) return;

            let venue = null;
            let originalName = null;

            if (type === 'custom') {
                venue = adminResources.venues[id];
                originalName = typeof venue === 'string' ? venue : venue.name;
                if (typeof venue === 'string') venue = { name: venue, type: '', block: '', capacity: '' };
            } else {
                originalName = id;
                let overrides = {};
                try { overrides = JSON.parse(localStorage.getItem('sece_builtin_venue_overrides') || '{}'); } catch (e) { }
                venue = overrides[id] || { name: id, type: 'Built-in', block: '', capacity: '' };
            }

            let modal = document.getElementById('editVenueModalDynamic');
            if (!modal) {
                document.body.insertAdjacentHTML('beforeend', `
            <div class="modal fade" id="editVenueModalDynamic" tabindex="-1">
                <div class="modal-dialog modal-dialog-centered">
                    <div class="modal-content bg-dark text-white border-secondary">
                        <div class="modal-header border-secondary">
                            <h5 class="modal-title text-info"><i class="fa-solid fa-pen me-2"></i> Edit Venue</h5>
                            <button type="button" class="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                        </div>
                        <div class="modal-body">
                            <form id="dynamicEditVenueForm">
                                <input type="hidden" id="editVenueOriginalName">
                                <input type="hidden" id="editVenueType">
                                <input type="hidden" id="editVenueCustomIndex">
                                <div class="mb-2">
                                    <label class="form-label small">Venue Name (Cannot change for Built-in)</label>
                                    <input type="text" id="editVenueName" class="form-control form-control-sm bg-dark text-white border-secondary" required>
                                </div>
                                <div class="mb-2">
                                    <label class="form-label small">Type (e.g., Lab, Lecture Hall)</label>
                                    <input type="text" id="editVenueTypeInput" class="form-control form-control-sm bg-dark text-white border-secondary">
                                </div>
                                <div class="mb-2">
                                    <label class="form-label small">Block</label>
                                    <input type="text" id="editVenueBlock" class="form-control form-control-sm bg-dark text-white border-secondary">
                                </div>
                                <div class="mb-3">
                                    <label class="form-label small">Capacity</label>
                                    <input type="text" id="editVenueCapacity" class="form-control form-control-sm bg-dark text-white border-secondary">
                                </div>
                                <div class="text-end">
                                    <button type="button" class="btn btn-sm btn-secondary" data-bs-dismiss="modal">Cancel</button>
                                    <button type="submit" class="btn btn-sm btn-success">Save Changes</button>
                                </div>
                            </form>
                        </div>
                    </div>
                </div>
            </div>
        `);

                document.getElementById('dynamicEditVenueForm').addEventListener('submit', function (e) {
                    e.preventDefault();
                    const origName = document.getElementById('editVenueOriginalName').value;
                    const t = document.getElementById('editVenueType').value;
                    const customIdx = document.getElementById('editVenueCustomIndex').value;

                    const name = document.getElementById('editVenueName').value.trim();
                    const typeVal = document.getElementById('editVenueTypeInput').value.trim();
                    const block = document.getElementById('editVenueBlock').value.trim();
                    const capacity = document.getElementById('editVenueCapacity').value.trim();

                    if (t === 'custom') {
                        adminResources.venues[customIdx] = { name, type: typeVal, block, capacity };
                        saveAdminResources();
                    } else {
                        let overrides = {};
                        try { overrides = JSON.parse(localStorage.getItem('sece_builtin_venue_overrides') || '{}'); } catch (e) { }
                        overrides[origName] = { name, type: typeVal, block, capacity };
                        localStorage.setItem('sece_builtin_venue_overrides', JSON.stringify(overrides));
                    }

                    bootstrap.Modal.getInstance(document.getElementById('editVenueModalDynamic')).hide();
                    renderAdminResourcesUI();
                    showToast('Venue Updated', `${name} has been updated.`);
                });
            }

            document.getElementById('editVenueOriginalName').value = originalName;
            document.getElementById('editVenueType').value = type;
            document.getElementById('editVenueCustomIndex').value = id;

            const nameInput = document.getElementById('editVenueName');
            nameInput.value = venue.name || originalName;
            nameInput.disabled = (type === 'builtin');

            document.getElementById('editVenueTypeInput').value = venue.type || '';
            document.getElementById('editVenueBlock').value = venue.block || '';
            document.getElementById('editVenueCapacity').value = venue.capacity || '';

            new bootstrap.Modal(document.getElementById('editVenueModalDynamic')).show();
        };

        window.deleteAdminVenue = function (type, id) {
            if (!adminOnly()) return;

            if (type === 'custom') {
                if (!confirm('Are you sure you want to delete this custom venue?')) return;
                const removed = adminResources.venues.splice(id, 1)[0];
                const removedName = String(removed?.name || removed || '').trim().toLowerCase();
                saveAdminResources();
                if (removedName && typeof apiFetch === 'function' && localStorage.getItem('jwt_token')) {
                    apiFetch('/api/operations/custom-venues').then(r => r && r.ok ? r.json() : []).then(list => {
                        (list || []).filter(item => String(item.name || '').trim().toLowerCase() === removedName)
                            .forEach(item => apiFetch(`/api/operations/custom-venues/${item.id}`, { method: 'DELETE' }).catch(() => {}));
                    }).catch(() => {});
                }
                renderAdminResourcesUI();
                showToast('Venue Deleted', `Custom venue removed.`);
            } else {
                if (!confirm('Are you sure you want to hide this built-in venue?')) return;
                let hidden = [];
                try { hidden = JSON.parse(localStorage.getItem('sece_hidden_builtin_venues') || '[]'); } catch (e) { }
                if (!hidden.includes(id)) {
                    hidden.push(id);
                    localStorage.setItem('sece_hidden_builtin_venues', JSON.stringify(hidden));
                }
                renderAdminResourcesUI();
                showToast('Venue Hidden', `Built-in venue hidden from list.`);
            }
        };


        function _getAdminSubjectExportRows() {
            const builtInDefaults = [
                { code: 'SE', title: 'Software Engineering', faculty: 'Dr.S.K.Harikarthick', venue: 'SF 04' },
                { code: 'JAVA', title: 'Java Programming', faculty: 'Mr.M.Karthickraja', venue: 'SF 04' },
                { code: 'AIML', title: 'Artificial Intelligence & ML', faculty: 'Dr.N.Saranya', venue: 'SF 04' },
                { code: 'DM', title: 'Discrete Mathematics', faculty: 'Dr.N.Murugavelli', venue: 'SF 04' },
                { code: 'DAA', title: 'Design & Analysis of Algorithms', faculty: 'Mr.R.Karthick', venue: 'SF 04' },
                { code: 'DBMS', title: 'Database Management Systems', faculty: 'Ms.E.Saranya', venue: 'SF 04' },
                { code: 'UHV', title: 'Universal Human Values', faculty: 'Dr.M.P.Sindhu', venue: 'SF 04' },
                { code: 'COE', title: 'Center of Excellence', faculty: 'Domain Experts', venue: 'COE Lab' },
                { code: 'SS', title: 'Soft Skills', faculty: 'Placement Team', venue: 'SF 04' },
                { code: 'ALT', title: 'Advanced Logical Thinking', faculty: 'Placement Team', venue: 'SF 05' },
                { code: 'LIB', title: 'Library Hour', faculty: '-', venue: 'Library' },
                { code: 'TWM', title: 'Tutor Ward Meeting', faculty: 'Class Advisor', venue: 'SF 04' },
                { code: 'AIML LAB', title: 'AIML Laboratory', faculty: 'Dr.N.Saranya / Dr.M.Praveen', venue: 'Intel AI Lab' },
                { code: 'JAVA LAB', title: 'Java Programming Laboratory', faculty: 'Mr.M.Karthickraja / Mr.B.Saravanan', venue: 'Full Stack Lab' },
                { code: 'SE LAB', title: 'Software Engineering Laboratory', faculty: 'Dr.S.K.Harikarthick / Mr.P.Arunprakash', venue: 'Intel AI Lab' },
                { code: 'DAA LAB', title: 'Design & Analysis Lab', faculty: 'Mr.R.Karthick / Ms.Rajeswari', venue: 'Full Stack Lab' },
                { code: 'DBMS LAB', title: 'Database Management Lab', faculty: 'Ms.E.Saranya / Dr.K.Suresh kumar', venue: 'Cloud & DevOps Lab' }
            ];
            let overrides = {};
            let hidden = [];
            try {
                overrides = JSON.parse(localStorage.getItem('sece_builtin_subject_overrides') || '{}');
                hidden = JSON.parse(localStorage.getItem('sece_hidden_builtin_subjects') || '[]');
            } catch (e) { }

            const byCode = new Map();
            const upsertMap = (item) => {
                const code = String(item.code || '').trim().toUpperCase();
                if (!code) return;
                byCode.set(code, {
                    'Subject Code': code,
                    'Subject Name': String(item.title || '').trim(),
                    'Faculty Incharge': String(item.faculty || '').trim(),
                    'Venue': String(item.venue || '').trim()
                });
            };

            builtInDefaults.filter(s => !hidden.includes(s.code)).forEach(s => {
                const ov = overrides[s.code] || {};
                upsertMap({
                    code: ov.code || s.code,
                    title: ov.title || s.title,
                    faculty: ov.faculty || s.faculty,
                    venue: ov.venue || s.venue
                });
            });
            (Array.isArray(courseReferenceList) ? courseReferenceList : []).forEach(c => {
                const code = String(c.short || (c.code || '').split(' ')[0] || '').trim().toUpperCase();
                if (!code || hidden.includes(code)) return;
                if (!byCode.has(code)) {
                    const ov = overrides[code] || {};
                    upsertMap({
                        code: ov.code || code,
                        title: ov.title || c.code || code,
                        faculty: ov.faculty || c.faculty || '',
                        venue: ov.venue || c.venue || ''
                    });
                }
            });
            (Array.isArray(adminResources.subjects) ? adminResources.subjects : []).forEach(s => {
                upsertMap({
                    code: s.code || s.short,
                    title: s.title,
                    faculty: s.faculty,
                    venue: s.venue
                });
            });
            return byCode;
        }

        async function downloadAdminSubjectExcel() {
            try {
                const headers = ['Subject Code', 'Subject Name', 'Faculty Incharge', 'Venue'];
                const byCode = _getAdminSubjectExportRows();

                if (typeof apiFetch === 'function' && localStorage.getItem('jwt_token')) {
                    const [customRes, sysRes] = await Promise.all([
                        apiFetch('/api/operations/custom-subjects').catch(() => null),
                        apiFetch('/api/subjects').catch(() => null)
                    ]);
                    if (sysRes && sysRes.ok) {
                        const sysList = await sysRes.json().catch(() => []);
                        (Array.isArray(sysList) ? sysList : []).forEach(s => {
                            const code = String(s.subjectCode || '').trim().toUpperCase();
                            if (!code || byCode.has(code)) return;
                            byCode.set(code, {
                                'Subject Code': code,
                                'Subject Name': s.subjectName || code,
                                'Faculty Incharge': s.assignedTeacher ? (s.assignedTeacher.displayName || `${s.assignedTeacher.firstName || ''} ${s.assignedTeacher.lastName || ''}`.trim()) : '',
                                'Venue': ''
                            });
                        });
                    }
                    if (customRes && customRes.ok) {
                        const dbList = await customRes.json().catch(() => []);
                        (Array.isArray(dbList) ? dbList : []).forEach(s => {
                            const code = String(s.subjectCode || s.shortName || '').trim().toUpperCase();
                            if (!code) return;
                            byCode.set(code, {
                                'Subject Code': code,
                                'Subject Name': String(s.title || '').trim(),
                                'Faculty Incharge': String(s.faculty || '').trim(),
                                'Venue': String(s.venue || '').trim()
                            });
                        });
                    }
                }

                const rows = Array.from(byCode.values());
                if (typeof window._exportRowsToExcel === 'function') {
                    window._exportRowsToExcel(headers, rows, 'Subjects', 'subjects_list', 'subject record(s)');
                }
            } catch (err) {
                console.error('Error exporting subjects Excel:', err);
                alert('Failed to download subjects Excel file: ' + (err.message || err));
            }
        }

        async function importAdminSubjectExcel(event) {
            if (!adminOnly()) return;
            const file = event.target.files[0];
            if (!file) return;

            try {
                if (!_isSupportedExcelUpload(file)) {
                    throw new Error('Invalid file uploaded for Subjects. Please select a valid .xlsx, .xls, or .csv file.');
                }
                const { rows, matrix } = await _readExcelTable(file);
                _validateExcelUploadSchema('SUBJECT', file, rows, matrix);
                if (!rows.length) {
                    throw new Error('The imported Subjects file has no data rows.');
                }

                let addedCount = 0;
                let updatedCount = 0;
                let skippedCount = 0;
                let dbFailedCount = 0;

                const workList = rows.map(r => ({
                    code: _pickCol(r, ['Subject Code', 'Code', 'Course Code', 'subjectCode']).toUpperCase(),
                    short: _pickCol(r, ['Short Name', 'Short', 'Abbreviation', 'shortName']).toUpperCase(),
                    title: _pickCol(r, ['Subject Name', 'Subject Title', 'Title', 'Name', 'subjectName']),
                    faculty: _pickCol(r, ['Faculty Incharge', 'Faculty', 'Handling Faculty', 'Teacher', 'faculty']),
                    venue: _pickCol(r, ['Venue', 'Room', 'Classroom', 'venue']),
                    category: _pickCol(r, ['Category', 'Type', 'category'])
                }));

                const builtInCodes = new Set([
                    'SE', 'JAVA', 'AIML', 'DM', 'DAA', 'DBMS', 'UHV', 'COE', 'SS', 'ALT', 'LIB', 'TWM',
                    'AIML LAB', 'JAVA LAB', 'SE LAB', 'DAA LAB', 'DBMS LAB',
                    ...(Array.isArray(courseReferenceList) ? courseReferenceList.map(c => String(c.short || c.code || '').trim().toUpperCase()) : [])
                ]);

                const existingCodes = new Set(builtInCodes);
                (adminResources.subjects || []).forEach(s => {
                    const c = String(s.code || '').trim().toUpperCase();
                    const sh = String(s.short || '').trim().toUpperCase();
                    if (c) existingCodes.add(c);
                    if (sh) existingCodes.add(sh);
                });
                if (typeof apiFetch === 'function' && localStorage.getItem('jwt_token')) {
                    const [csRes, coreRes] = await Promise.all([
                        apiFetch('/api/operations/custom-subjects').catch(() => null),
                        apiFetch('/api/subjects').catch(() => null)
                    ]);
                    if (csRes && csRes.ok) {
                        const csList = await csRes.json().catch(() => []);
                        (Array.isArray(csList) ? csList : []).forEach(s => {
                            const c = String(s.subjectCode || '').trim().toUpperCase();
                            const sh = String(s.shortName || '').trim().toUpperCase();
                            if (c) existingCodes.add(c);
                            if (sh) existingCodes.add(sh);
                        });
                    }
                    if (coreRes && coreRes.ok) {
                        const coreList = await coreRes.json().catch(() => []);
                        (Array.isArray(coreList) ? coreList : []).forEach(s => {
                            const c = String(s.subjectCode || '').trim().toUpperCase();
                            const n = String(s.subjectName || '').trim().toUpperCase();
                            if (c) existingCodes.add(c);
                            if (n) existingCodes.add(n);
                        });
                    }
                }

                const seenInFile = new Set();
                let duplicateCount = 0;
                let existingCount = 0;

                for (const item of workList) {
                    const code = item.code;
                    const title = item.title;
                    if (!code || !title) { skippedCount++; continue; }

                    const short = item.short || code;
                    if (seenInFile.has(code) || seenInFile.has(short)) {
                        duplicateCount++;
                        continue;
                    }
                    seenInFile.add(code);
                    seenInFile.add(short);

                    if (existingCodes.has(code) || existingCodes.has(short)) {
                        existingCount++;
                        continue;
                    }

                    const isLab = /lab/i.test(item.category || '') || /lab/i.test(title) || /\blab\b/i.test(code);
                    const category = item.category && item.category.startsWith('cat-')
                        ? item.category
                        : (isLab ? 'cat-lab' : 'cat-theory');
                    const subjObj = { short, code, title, faculty: item.faculty, category, venue: item.venue };

                    adminResources.subjects.push(subjObj);
                    existingCodes.add(code);
                    existingCodes.add(short);
                    addedCount++;

                    if (typeof apiFetch === 'function' && localStorage.getItem('jwt_token')) {
                        try {
                            const opRes = await apiFetch('/api/operations/custom-subjects', {
                                method: 'POST',
                                body: JSON.stringify({
                                    shortName: short,
                                    subjectCode: code,
                                    title: title,
                                    faculty: item.faculty,
                                    category: category,
                                    venue: item.venue
                                })
                            });
                            if (!opRes || !opRes.ok) dbFailedCount++;
                            await apiFetch('/api/subjects', {
                                method: 'POST',
                                body: JSON.stringify({
                                    subjectCode: code,
                                    subjectName: title,
                                    type: isLab ? 'LAB' : 'THEORY',
                                    credits: 3
                                })
                            }).catch(() => {});
                        } catch (syncErr) {
                            dbFailedCount++;
                        }
                    }
                }

                if (addedCount > 0) {
                    saveAdminResources();
                    mergeCustomSubjectsIntoCourseList();
                    renderAdminResourcesUI();
                    renderCourseRefTable();
                    populateEditSubjectSelect();
                    if (typeof window.invalidateTtSuggestionCatalog === 'function') {
                        window.invalidateTtSuggestionCatalog(true);
                    }
                }
                const removedParts = [];
                if (duplicateCount > 0) removedParts.push(`${duplicateCount} duplicate(s) in file`);
                if (existingCount > 0) removedParts.push(`${existingCount} already in DB`);
                if (skippedCount > 0) removedParts.push(`${skippedCount} invalid`);
                if (addedCount > 0 || duplicateCount > 0 || existingCount > 0) {
                    const note = dbFailedCount > 0 ? ` (${dbFailedCount} failed DB sync)` : '';
                    const remTxt = removedParts.length ? `; removed ${removedParts.join(', ')}` : '';
                    showToast(
                        addedCount > 0 ? 'Import Successful' : 'No New Subjects to Import',
                        `Uploaded ${addedCount} new subject(s)${note}${remTxt}.`,
                        addedCount > 0 ? 'success' : 'warning'
                    );
                } else {
                    alert('No valid subjects were found. Ensure Subject Code and Subject Name columns are populated.');
                }
            } catch (error) {
                console.error('Error parsing Excel:', error);
                const msg = error?.message || 'Invalid file uploaded for Subjects.';
                showToast('Invalid Excel File', msg, 'danger');
                alert(msg);
            } finally {
                event.target.value = '';
            }
        }

        function removeAdminSubject(idx) {
            if (!adminOnly()) return;
            const removed = adminResources.subjects.splice(idx, 1)[0];
            saveAdminResources();
            const ci = courseReferenceList.findIndex(c => c.short === removed.short);
            if (ci >= 0) courseReferenceList.splice(ci, 1);
            renderAdminResourcesUI();
            renderCourseRefTable();
            populateEditSubjectSelect();
            showToast('Subject Removed', `${removed.short} was removed from custom resources.`);
        }


        function handleAdminAddClass(e) {
            e.preventDefault();
            if (!adminOnly()) return;
            const dept = document.getElementById('adminClassDept').value.trim();
            const name = document.getElementById('adminClassName').value.trim();
            const classroom = document.getElementById('adminClassRoom').value.trim();
            const capacityInput = document.getElementById('adminClassCapacity');
            const capacity = capacityInput ? parseInt(capacityInput.value) : 60;

            if (activeSections.some(s => s.name.toLowerCase() === name.toLowerCase())) {
                alert('That class/section already exists.');
                return;
            }
            activeSections.push({ dept, name, classroom, capacity });
            saveSections();
            renderSectionsList();
            document.getElementById('adminClassForm').reset();
            showToast('Class Added', `${name} was saved.`);
        }

        function handleAddVenue(e) {
            e.preventDefault();
            if (!adminOnly()) return;
            const venueName = document.getElementById('newVenueName').value.trim();
            const type = document.getElementById('newVenueType') ? document.getElementById('newVenueType').value.trim() : '';
            const block = document.getElementById('newVenueBlock') ? document.getElementById('newVenueBlock').value.trim() : '';
            const capacity = document.getElementById('newVenueCapacity') ? document.getElementById('newVenueCapacity').value.trim() : '';

            if (!venueName) return;

            // Check built-in venues too
            const builtInVenueNames = new Set([
                'SF 04', 'SF 05', 'Library', 'Intel AI Lab', 'Full Stack Lab', 'Cloud & DevOps Lab', 'COE Lab', '1CloudHub'
            ]);
            courseReferenceList.forEach(c => { if (c.venue && c.venue !== '-' && c.venue !== 'TBD') builtInVenueNames.add(c.venue.trim().toLowerCase()); });
            activeSections.forEach(s => { if (s.classroom && s.classroom !== '-' && s.classroom !== 'TBD') builtInVenueNames.add(s.classroom.trim().toLowerCase()); });

            const isBuiltIn = builtInVenueNames.has(venueName.toLowerCase());
            const isCustom = adminResources.venues.some(v => (typeof v === 'string' ? v.toLowerCase() : v.name.toLowerCase()) === venueName.toLowerCase());

            if (isBuiltIn || isCustom) {
                alert('That venue already exists.');
                return;
            }

            const venueObj = { name: venueName, type: type, block: block, capacity: capacity };
            adminResources.venues.push(venueObj);
            saveAdminResources();
            if (typeof apiFetch === 'function' && localStorage.getItem('jwt_token')) {
                apiFetch('/api/operations/custom-venues', {
                    method: 'POST',
                    body: JSON.stringify({ name: venueName, venueType: type, block: block, capacity: capacity })
                }).catch(() => {});
            }
            renderAdminResourcesUI();
            populateEditVenueSelect();
            document.getElementById('adminVenueForm').reset();
            showToast('Venue Added', `${venueName} is now available in Edit Period.`);
        }

        async function downloadAdminVenueExcel() {
            try {
                const headers = ['Venue Name', 'Type', 'Block', 'Capacity'];
                const byName = new Map();
                const putVenue = (name, type, block, capacity) => {
                    const clean = String(name || '').trim();
                    if (!clean || clean === '-' || clean === 'TBD') return;
                    byName.set(clean.toLowerCase(), {
                        'Venue Name': clean,
                        'Type': String(type || 'Classroom').trim(),
                        'Block': String(block || '').trim(),
                        'Capacity': String(capacity ?? '').trim()
                    });
                };

                const { customList, builtInList } = _getAdminEnrolledVenuesList();
                builtInList.forEach(v => putVenue(v.name, v.type === 'Built-in' ? 'Classroom' : v.type, v.block, v.capacity));
                customList.forEach(v => putVenue(v.name, v.type, v.block, v.capacity));

                if (typeof apiFetch === 'function' && localStorage.getItem('jwt_token')) {
                    const [roomRes, labRes, customRes] = await Promise.all([
                        apiFetch('/api/classrooms').catch(() => null),
                        apiFetch('/api/laboratories').catch(() => null),
                        apiFetch('/api/operations/custom-venues').catch(() => null)
                    ]);
                    if (roomRes && roomRes.ok) {
                        const rooms = await roomRes.json().catch(() => []);
                        (Array.isArray(rooms) ? rooms : []).forEach(r => putVenue(r.roomNumber, 'Classroom', r.building || r.block || '', r.capacity || ''));
                    }
                    if (labRes && labRes.ok) {
                        const labs = await labRes.json().catch(() => []);
                        (Array.isArray(labs) ? labs : []).forEach(l => putVenue(l.labName, 'Lab', l.building || l.block || '', l.capacity || ''));
                    }
                    if (customRes && customRes.ok) {
                        const cvs = await customRes.json().catch(() => []);
                        (Array.isArray(cvs) ? cvs : []).forEach(v => putVenue(v.name, v.venueType || 'Classroom', v.block || '', v.capacity || ''));
                    }
                }

                const rows = Array.from(byName.values());
                if (typeof window._exportRowsToExcel === 'function') {
                    window._exportRowsToExcel(headers, rows, 'Venues', 'venues_list', 'venue record(s)');
                }
            } catch (err) {
                console.error('Error exporting venues Excel:', err);
                alert('Failed to download venues Excel file: ' + (err.message || err));
            }
        }

        async function importAdminVenueExcel(event) {
            if (!adminOnly()) return;
            const file = event.target.files[0];
            if (!file) return;

            try {
                if (!_isSupportedExcelUpload(file)) {
                    throw new Error('Invalid file uploaded for Venues. Please select a valid .xlsx, .xls, or .csv file.');
                }
                const { rows, matrix } = await _readExcelTable(file);
                _validateExcelUploadSchema('VENUE', file, rows, matrix);
                if (!rows.length) {
                    throw new Error('The imported Venues file has no data rows.');
                }

                const builtInVenueSet = new Set([
                    'sf 04', 'sf 05', 'library', 'intel ai lab', 'full stack lab', 'cloud & devops lab', 'coe lab', '1cloudhub'
                ]);
                courseReferenceList.forEach(c => { if (c.venue && c.venue !== '-' && c.venue !== 'TBD') builtInVenueSet.add(c.venue.trim().toLowerCase()); });
                activeSections.forEach(s => { if (s.classroom && s.classroom !== '-' && s.classroom !== 'TBD') builtInVenueSet.add(s.classroom.trim().toLowerCase()); });

                let builtInVenueOverrides = {};
                let hiddenBuiltInVenues = [];
                try {
                    builtInVenueOverrides = JSON.parse(localStorage.getItem('sece_builtin_venue_overrides') || '{}');
                    hiddenBuiltInVenues = JSON.parse(localStorage.getItem('sece_hidden_builtin_venues') || '[]');
                } catch (e) { }

                const workList = rows.map(r => ({
                    venueName: _pickCol(r, ['Venue Name', 'Venue', 'Room', 'Room Number', 'Lab Name', 'Classroom', 'Name', 'name']),
                    type: _pickCol(r, ['Type', 'Venue Type', 'venueType', 'Category']),
                    block: _pickCol(r, ['Block', 'Building', 'block']),
                    capacity: _pickCol(r, ['Capacity', 'Seats', 'capacity'])
                }));

                let addedCount = 0;
                let duplicateCount = 0;
                let existingCount = 0;
                let skippedCount = 0;
                let dbFailedCount = 0;

                const existingVenues = new Set(builtInVenueSet);
                (adminResources.venues || []).forEach(v => {
                    const name = String(typeof v === 'string' ? v : (v.name || '')).trim().toLowerCase();
                    if (name) existingVenues.add(name);
                });
                if (typeof apiFetch === 'function' && localStorage.getItem('jwt_token')) {
                    const [cvRes, rmRes, lbRes] = await Promise.all([
                        apiFetch('/api/operations/custom-venues').catch(() => null),
                        apiFetch('/api/classrooms').catch(() => null),
                        apiFetch('/api/laboratories').catch(() => null)
                    ]);
                    if (cvRes && cvRes.ok) {
                        const list = await cvRes.json().catch(() => []);
                        (Array.isArray(list) ? list : []).forEach(v => {
                            const n = String(v.name || '').trim().toLowerCase();
                            if (n) existingVenues.add(n);
                        });
                    }
                    if (rmRes && rmRes.ok) {
                        const list = await rmRes.json().catch(() => []);
                        (Array.isArray(list) ? list : []).forEach(r => {
                            const n = String(r.roomNumber || '').trim().toLowerCase();
                            if (n) existingVenues.add(n);
                        });
                    }
                    if (lbRes && lbRes.ok) {
                        const list = await lbRes.json().catch(() => []);
                        (Array.isArray(list) ? list : []).forEach(l => {
                            const n = String(l.labName || '').trim().toLowerCase();
                            if (n) existingVenues.add(n);
                        });
                    }
                }

                const seenInFile = new Set();

                for (const item of workList) {
                    const venueName = item.venueName;
                    if (!venueName) { skippedCount++; continue; }

                    const lower = venueName.toLowerCase();
                    if (seenInFile.has(lower)) {
                        duplicateCount++;
                        continue;
                    }
                    seenInFile.add(lower);

                    if (existingVenues.has(lower)) {
                        existingCount++;
                        continue;
                    }

                    const venueObj = {
                        name: venueName,
                        type: item.type || (/lab/i.test(venueName) ? 'Lab' : 'Classroom'),
                        block: item.block !== '' ? item.block : '',
                        capacity: item.capacity !== '' ? item.capacity : ''
                    };

                    adminResources.venues.push(venueObj);
                    existingVenues.add(lower);
                    addedCount++;

                    if (typeof apiFetch === 'function' && localStorage.getItem('jwt_token')) {
                        try {
                            const opRes = await apiFetch('/api/operations/custom-venues', {
                                method: 'POST',
                                body: JSON.stringify({
                                    name: venueObj.name,
                                    venueType: venueObj.type,
                                    block: venueObj.block,
                                    capacity: String(venueObj.capacity || '')
                                })
                            });
                            if (!opRes || !opRes.ok) dbFailedCount++;
                        } catch (syncErr) {
                            dbFailedCount++;
                        }
                    }
                }

                if (addedCount > 0) {
                    saveAdminResources();
                    renderAdminResourcesUI();
                    populateEditVenueSelect();
                    if (typeof _loadReadOnlyEnrolledCatalog === 'function') {
                        await _loadReadOnlyEnrolledCatalog().catch(() => {});
                    }
                    if (typeof window.invalidateTtSuggestionCatalog === 'function') {
                        window.invalidateTtSuggestionCatalog(true);
                    }
                }
                const removedParts = [];
                if (duplicateCount > 0) removedParts.push(`${duplicateCount} duplicate(s) in file`);
                if (existingCount > 0) removedParts.push(`${existingCount} already in DB`);
                if (skippedCount > 0) removedParts.push(`${skippedCount} invalid`);
                if (addedCount > 0 || duplicateCount > 0 || existingCount > 0) {
                    const note = dbFailedCount > 0 ? ` (${dbFailedCount} failed DB sync)` : '';
                    const remTxt = removedParts.length ? `; removed ${removedParts.join(', ')}` : '';
                    showToast(
                        addedCount > 0 ? 'Import Successful' : 'No New Venues to Import',
                        `Uploaded ${addedCount} new venue(s)${note}${remTxt}.`,
                        addedCount > 0 ? 'success' : 'warning'
                    );
                } else {
                    alert('No valid venues were found. Ensure Venue Name column is populated.');
                }
            } catch (error) {
                console.error('Error parsing Excel:', error);
                const msg = error?.message || 'Invalid file uploaded for Venues.';
                showToast('Invalid Excel File', msg, 'danger');
                alert(msg);
            } finally {
                event.target.value = '';
            }
        }

        function removeAdminVenue(idx) {
            if (!adminOnly()) return;
            const removed = adminResources.venues.splice(idx, 1)[0];
            saveAdminResources();
            renderAdminResourcesUI();
            populateEditVenueSelect();
            showToast('Venue Removed', `${removed} was removed.`);
        }

        function populateEditSubjectSelect() {
            const select = document.getElementById('editSubjectSelect');
            if (!select) return;
            const current = select.value;
            const defaults = [
                ['ALT', 'U23EM753 Advanced Logical Thinking (Placement Team)'],
                ['SE', 'U23IT481 Software Engineering'],
                ['JAVA', 'U23CS491 Java Programming'],
                ['AIML', 'U23AM495 Artificial Intelligence & ML'],
                ['DM', 'U23MA204 Discrete Mathematics'],
                ['DAA', 'U23CS403 Design & Analysis of Algorithms'],
                ['DBMS', 'U23CS404 Database Management Systems'],
                ['JAVA LAB', 'Full Stack Lab'],
                ['SE LAB', 'Intel AI Lab'],
                ['DAA LAB', 'Full Stack Lab'],
                ['DBMS LAB', 'Cloud & DevOps Lab'],
                ['COE', 'Center of Excellence'],
                ['UHV', 'Universal Human Values'],
                ['SS', 'Soft Skills'],
                ['LIB', 'Library'],
                ['TWM', 'Total Wellness Management'],
                ['AIML Project', 'Project Lab'],
                ['JAVA PROJECT', 'Full Stack Lab']
            ];
            const entries = [...defaults];
            adminResources.subjects.forEach(s => {
                if (!entries.some(e => e[0] === s.short)) entries.push([s.short, `${s.code} ${s.title}`]);
            });
            const liveCatalog = window._ttSuggestionCatalog;
            if (liveCatalog && Array.isArray(liveCatalog.subjects)) {
                liveCatalog.subjects.forEach(s => {
                    if (s.label && !entries.some(e => e[0].toUpperCase() === s.label.toUpperCase())) {
                        entries.push([s.label, s.title || s.code || s.label]);
                    }
                });
            }
            const datalist = document.getElementById('subjectOptions');
            if (datalist) {
                datalist.innerHTML = entries.map(([value, label]) =>
                    `<option value="${value.replace(/"/g, '&quot;')}">${value} - ${label}</option>`
                ).join('');
            }
            if (current) select.value = current;
        }

        function populateEditVenueSelect() {
            const input = document.getElementById('editVenue');
            if (!input || input.tagName === 'SELECT') return;
            let dl = document.getElementById('savedVenueOptions');
            if (!dl) {
                dl = document.createElement('datalist');
                dl.id = 'savedVenueOptions';
                document.body.appendChild(dl);
                input.setAttribute('list', 'savedVenueOptions');
            }
            const seen = new Set();
            const opts = [];
            const addV = (name) => {
                const clean = String(typeof name === 'string' ? name : (name && (name.name || name.label)) || '').trim();
                if (!clean || clean === '-' || clean.toUpperCase() === 'TBA' || seen.has(clean.toUpperCase())) return;
                seen.add(clean.toUpperCase());
                opts.push(clean);
            };
            ['SF 04', 'SF 05', 'Library', 'Intel AI Lab', 'Full Stack Lab', 'Cloud & DevOps Lab', 'COE Lab', '1CloudHub'].forEach(addV);
            (adminResources.venues || []).forEach(addV);
            (activeSections || []).forEach(s => addV(s.classroom));
            const liveCatalog = window._ttSuggestionCatalog;
            if (liveCatalog && Array.isArray(liveCatalog.venues)) liveCatalog.venues.forEach(addV);
            dl.innerHTML = opts.map(v => `<option value="${v.replace(/"/g, '&quot;')}"></option>`).join('');

            // Keep Staff datalist (#savedStaffOptions) synced for Edit Period modal too
            const staffDl = document.getElementById('savedStaffOptions');
            if (staffDl) {
                const staffSeen = new Set();
                const staffNames = [];
                const addS = (n) => {
                    const clean = String(typeof n === 'string' ? n : (n && (n.label || n.name)) || '').trim();
                    if (!clean || clean === '-' || staffSeen.has(clean.toUpperCase())) return;
                    staffSeen.add(clean.toUpperCase());
                    staffNames.push(clean);
                };
                if (Array.isArray(staffDirectory)) staffDirectory.forEach(addS);
                if (liveCatalog && Array.isArray(liveCatalog.staff)) liveCatalog.staff.forEach(addS);
                staffDl.innerHTML = staffNames.map(s => `<option value="${s.replace(/"/g, '&quot;')}"></option>`).join('');
            }
        }

        // =========================
        // PERSISTENT NOTIFICATION REGISTRATION (per logged-in user)
        // =========================
        function currentNotifKey() {
            const username = localStorage.getItem('sece_logged_in_user');
            return username ? 'sece_notif_' + username.toLowerCase() : null;
        }

        function loadNotificationRecord() {
            const key = currentNotifKey();
            if (!key) return null;
            try {
                const saved = localStorage.getItem(key);
                return saved ? JSON.parse(saved) : null;
            } catch (error) {
                console.error('Unable to load notification record:', error);
                return null;
            }
        }

        function saveNotificationRecord(record) {
            const key = currentNotifKey();
            if (!key) return;
            localStorage.setItem(key, JSON.stringify(record));
        }

        // Open modal, pre-filling with any previously saved registration
        function openNotificationModal() {
            const record = loadNotificationRecord();
            if (record) {
                document.getElementById('notifName').value = record.name || '';
                document.getElementById('notifEmail').value = record.email || '';
                document.getElementById('notifPhone').value = record.phone || '';
                document.getElementById('prefClassAlert').checked = record.prefs?.classAlert !== false;
                document.getElementById('prefChangeAlert').checked = record.prefs?.changeAlert !== false;
                document.getElementById('prefWednesdayALT').checked = record.prefs?.wednesdayALT !== false;
            } else {
                document.getElementById('notifRegisterForm').reset();
            }
            const modal = new bootstrap.Modal(document.getElementById('notificationModal'));
            modal.show();
        }

        // Handle Notification Registration Submit
        function handleNotificationRegister(e) {
            e.preventDefault();
            const name = document.getElementById('notifName').value;
            const email = document.getElementById('notifEmail').value;
            const phone = document.getElementById('notifPhone').value;
            const prefs = {
                classAlert: document.getElementById('prefClassAlert').checked,
                changeAlert: document.getElementById('prefChangeAlert').checked,
                wednesdayALT: document.getElementById('prefWednesdayALT').checked
            };

            saveNotificationRecord({ name, email, phone, prefs, registeredAt: new Date().toISOString() });
            renderNotificationStatus();

            const modalEl = document.getElementById('notificationModal');
            const modal = bootstrap.Modal.getInstance(modalEl);
            modal.hide();

            showToast('Registration Saved!', `${name} will get alerts at ${email} & ${phone}. Saved -” visible next time you log in.`);
        }

        // Render the "My Notifications" status panel + bell button label
        function renderNotificationStatus() {
            const panel = document.getElementById('notifStatusPanel');
            const bellLabel = document.getElementById('notifBellLabel');
            if (!panel) return;

            if (!currentUserRole) {
                panel.classList.add('d-none');
                return;
            }
            panel.classList.remove('d-none');

            const record = loadNotificationRecord();
            if (record) {
                if (bellLabel) bellLabel.innerText = 'Notifications Active';
                const activePrefs = [];
                if (record.prefs?.classAlert) activePrefs.push('15-min class reminder');
                if (record.prefs?.changeAlert) activePrefs.push('period-change alerts');
                if (record.prefs?.wednesdayALT) activePrefs.push('Wednesday ALT reminder');
                panel.className = 'alert alert-success py-2 px-3 border-0 rounded-3 mb-3 shadow-sm small';
                panel.innerHTML = `<i class="fa-solid fa-bell-on me-2"></i>
            <strong>Notifications ON</strong> for ${record.name} -” ${record.email} / ${record.phone}.
            ${activePrefs.length ? 'Subscribed: ' + activePrefs.join(', ') + '.' : ''}
            <a href="#" class="ms-2" onclick="event.preventDefault(); openNotificationModal();">Update</a>`;
            } else {
                if (bellLabel) bellLabel.innerText = 'Register SMS / Email Alerts';
                panel.className = 'alert alert-secondary py-2 px-3 border-0 rounded-3 mb-3 shadow-sm small';
                panel.innerHTML = `<i class="fa-solid fa-bell-slash me-2"></i>
            You're not registered for SMS/Email alerts yet.
            <a href="#" class="ms-1" onclick="event.preventDefault(); openNotificationModal();">Register now</a>`;
            }
        }

        window.verifyRecoveryMobile = async function () {
            const userType = document.getElementById('fpUserType').value;
            const identifier = document.getElementById('fpIdentifier').value.trim();
            const mobile = document.getElementById('fpMobile').value.replace(/\D/g, '');
            const email = document.getElementById('fpAdminEmail')?.value.trim() || '';
            const status = document.getElementById('fpRecoveryStatus');
            const verifyButton = document.getElementById('fpVerifyButton');

            invalidateRecoveryVerification();
            if (!identifier) {
                if (status) status.textContent = 'Enter your username first.';
                return;
            }
            if (userType !== 'ADMIN' && !/^\d{10}$/.test(mobile)) {
                if (status) status.textContent = 'Enter the registered 10-digit mobile number.';
                return;
            }
            if (userType === 'ADMIN' && !email) {
                if (status) status.textContent = 'Enter the administrator email address.';
                return;
            }

            const params = new URLSearchParams({ username: identifier, accountType: userType });
            if (userType === 'ADMIN') params.set('email', email);
            else params.set('mobile', mobile);
            if (verifyButton) verifyButton.disabled = true;
            if (status) status.textContent = 'Verifying account details...';

            try {
                const response = await fetch('/api/auth/verify-recovery', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
                    body: params.toString()
                });
                await readAuthResponse(response);

                const form = document.getElementById('forgotPasswordForm');
                form.dataset.recoveryVerified = 'true';
                ['fpNewPassword', 'fpConfirmPassword'].forEach(id => {
                    document.getElementById(id).disabled = false;
                });
                document.getElementById('fpSubmitButton').disabled = false;
                if (status) {
                    status.textContent = userType === 'ADMIN'
                        ? 'Administrator email verified. You can now set a new password.'
                        : 'Mobile number verified. You can now set a new password.';
                    status.className = 'small mb-3 text-success';
                }
            } catch (error) {
                if (status) {
                    status.textContent = error.message || 'Could not verify the account details.';
                    status.className = 'small mb-3 text-danger';
                }
            } finally {
                if (verifyButton) verifyButton.disabled = false;
            }
        };

        // Handle Forgot Password Submit
        async function handleForgotPasswordSubmit(e) {
            e.preventDefault();
            const form = document.getElementById('forgotPasswordForm');
            if (form.dataset.recoveryVerified !== 'true') {
                alert('Verify your registered mobile number before setting a new password.');
                return;
            }

            const userType = document.getElementById('fpUserType').value;
            const identifier = document.getElementById('fpIdentifier').value.trim();
            const mobile = document.getElementById('fpMobile').value.replace(/\D/g, '');
            const email = document.getElementById('fpAdminEmail')?.value.trim() || '';
            const newPassword = document.getElementById('fpNewPassword').value;
            const confirmPassword = document.getElementById('fpConfirmPassword').value;

            if (!isLowercaseAlnum(newPassword) || !isLowercaseAlnum(confirmPassword) || newPassword.length < 4) {
                alert('Password must contain at least 4 lowercase letters/numbers and no spaces or symbols.');
                return;
            }
            if (newPassword !== confirmPassword) {
                alert('Passwords do not match.');
                return;
            }

            const params = new URLSearchParams({
                username: identifier,
                newPassword
            });
            let endpoint = '/api/auth/reset-password/mobile';
            if (userType === 'ADMIN') {
                endpoint = '/api/auth/reset-password';
                params.set('email', email);
            } else {
                params.set('accountType', userType);
                params.set('mobile', mobile);
            }

            const submitButton = document.getElementById('fpSubmitButton');
            if (submitButton) submitButton.disabled = true;
            try {
                const response = await fetch(endpoint, {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
                    body: params.toString()
                });
                const result = await readAuthResponse(response);

                const modalEl = document.getElementById('forgotPasswordModal');
                const modal = bootstrap.Modal.getInstance(modalEl);
                if (modal) modal.hide();
                form.reset();
                updateForgotPasswordHint();
                showToast('Password Reset Successfully!', result.message || 'You can now sign in with your new password.');
            } catch (error) {
                const status = document.getElementById('fpRecoveryStatus');
                if (status) {
                    status.textContent = error.message || 'Password reset failed.';
                    status.className = 'small mb-3 text-danger';
                }
                if (submitButton) submitButton.disabled = false;
            }
        }

        function safetyNormalizePhone(value) {
            return String(value || '').replace(/\D/g, '');
        }

        function downloadTimetablePNG() {
            const isAdminView = (typeof currentUserRole !== 'undefined' && currentUserRole === 'ADMIN') ||
                window.location.pathname.includes('/admin');
            if (isAdminView && window._downloadTtEnabled === false) {
                showToast('Download Disabled', 'Admin Download TT option is currently disabled.');
                return;
            }
            showToast('Generating Timetable PNG...', 'Capturing high-resolution image...');
            let element = document.getElementById('timetableCaptureArea');
            let fileName = `SRI_ESHWAR_TIMETABLE_${currentSection}_2026.png`;

            if (currentUserRole === 'FACULTY' && (!element || !element.offsetParent)) {
                element = document.getElementById('facultyPersonalTTArea');
                const uname = String(localStorage.getItem('sece_logged_in_user') || 'faculty').toUpperCase();
                fileName = `FACULTY_TIMETABLE_${uname}_2026.png`;
            }

            if (!element) {
                showToast('Download Error', 'No timetable visible to capture.');
                return;
            }

            html2canvas(element, {
                backgroundColor: '#0b0f17',
                scale: 2
            }).then(canvas => {
                const link = document.createElement('a');
                link.download = fileName;
                link.href = canvas.toDataURL('image/png');
                document.body.appendChild(link);
                link.click();
                document.body.removeChild(link);
                showToast('PNG Downloaded!', `Saved ${fileName} to your device.`);
            }).catch(err => {
                console.error(err);
                showToast('Download Error', 'Could not generate PNG image.');
            });
        }

        // Export Timetable as CSV
        /* replaced */

        // =============================================
        // PERIOD NOTIFICATIONS -” Backend API Storage
        // Data is persisted to the database so ALL
        // users (students, faculty, admin) see updates.
        // =============================================
        const PERIOD_NOTIFICATIONS_KEY = 'sece_period_notifications_v2'; // kept for legacy purge

        // In-memory cache of notifications fetched from API
        let _periodNotifCache = null;

        async function fetchPeriodNotificationsFromAPI() {
            try {
                const data = await operationsApiRequest('/api/operations/period-notifications');
                if (!Array.isArray(data)) throw new Error('Period notification response was invalid.');
                // Map backend PeriodNotification entity fields to frontend shape
                _periodNotifCache = data.map(n => ({
                    _id: n.id,
                    date: n.date,
                    day: n.day || n.dayOfWeek || '',
                    period: n.periodIndex,
                    section: n.sectionName || '',
                    originalFaculty: n.originalFaculty || '',
                    staff: n.staff || '',
                    subject: n.reason || '',
                    reason: n.reason || '',
                    venue: '',
                    source: n.source || 'manual'
                })).filter(n => n.date >= todayDateStr());
                updateWebsiteNotificationBadge(_periodNotifCache);
                return _periodNotifCache;
            } catch (e) {
                console.warn('Period notifications API unavailable, using localStorage fallback:', e);
                try {
                    const a = JSON.parse(localStorage.getItem(PERIOD_NOTIFICATIONS_KEY) || '[]');
                    return Array.isArray(a) ? a : [];
                } catch (_) { return []; }
            }
        }

        function updateWebsiteNotificationBadge(notifList) {
            const badge = document.getElementById('headerNotifBadge');
            if (!badge) return;
            const arr = Array.isArray(notifList) ? notifList : loadPeriodNotifications();
            let count = 0;
            if (currentUserRole === 'STUDENT') {
                const rec = typeof currentStudentRecord === 'function' ? currentStudentRecord() : null;
                const studentSec = (rec && rec.sec) || localStorage.getItem('sece_last_viewed_section') || currentSection || '';
                const normStu = normalizeSectionCompare(studentSec);
                count = arr.filter(n => {
                    const nSec = normalizeSectionCompare(n.section);
                    return normStu && nSec && nSec === normStu;
                }).length;
            } else {
                count = arr.length;
            }
            if (count > 0) {
                badge.innerText = String(count);
                badge.style.display = 'inline-block';
            } else {
                badge.style.display = 'none';
            }
        }

        function loadPeriodNotifications() {
            // Return the in-memory cache synchronously (populated by fetchPeriodNotificationsFromAPI)
            if (_periodNotifCache !== null) return _periodNotifCache.filter(n => n.date >= todayDateStr());
            // Fallback: localStorage
            try {
                const a = JSON.parse(localStorage.getItem(PERIOD_NOTIFICATIONS_KEY) || '[]');
                return Array.isArray(a) ? a : [];
            } catch (_) { return []; }
        }

        async function savePeriodNotificationToAPI(notif) {
            // Map frontend shape to backend PeriodNotification entity fields
            const payload = {
                date: notif.date,
                day: notif.day,
                periodIndex: notif.period,
                sectionName: notif.section || '',
                originalFaculty: notif.originalFaculty || '',
                staff: notif.staff || '',
                reason: notif.subject || notif.reason || '',
                source: notif.source || 'manual'
            };
            const saved = await operationsApiRequest('/api/operations/period-notifications', {
                method: 'POST',
                body: JSON.stringify(payload)
            });
            await fetchPeriodNotificationsFromAPI();
            return saved;
        }

        async function deletePeriodNotificationFromAPI(notif) {
            if (notif && notif._id) {
                await operationsApiRequest('/api/operations/period-notifications/' + notif._id, { method: 'DELETE' });
                await fetchPeriodNotificationsFromAPI();
                return;
            }
            throw new Error('Cannot delete a notification that is not persisted on the server.');
        }

        function savePeriodNotifications(a) {
            // Keep localStorage in sync as a fallback
            localStorage.setItem(PERIOD_NOTIFICATIONS_KEY, JSON.stringify(a));
            if (_periodNotifCache !== null) _periodNotifCache = a;
        }
        function getDateForDayName(dayName) {
            const today = new Date();
            const names = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
            const target = names.indexOf(dayName);
            if (target < 0) return todayDateStr();
            const diff = (target - today.getDay() + 7) % 7;
            const d = new Date(today);
            d.setDate(today.getDate() + diff);
            return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
        }
        function purgeExpiredPeriodNotifications() {
            const today = todayDateStr();
            const all = loadPeriodNotifications();
            return all.filter(n => n.date >= today);
        }
        async function renderPeriodNotifications() {
            const el = document.getElementById('periodNotificationsList'); if (!el) return;
            el.innerHTML = '<div class="text-center text-muted py-3"><i class="fa-solid fa-spinner fa-spin me-2"></i>Loading notifications...</div>';
            await fetchPeriodNotificationsFromAPI();
            const arr = purgeExpiredPeriodNotifications();

            // Filter to only show notifications for the CURRENT view's Section if applicable, unless they don't have a section attached.
            // Filter strictly to ONLY show notifications for the Student's own Class / Section
            let filteredArr = arr;
            // Only strictly filter by section for Students. Faculty and Admins need to see all active notifications.
            if (currentUserRole === 'STUDENT') {
                let studentSec = localStorage.getItem('sece_last_viewed_section') || currentSection || '';
                if (typeof currentStudentRecord === 'function') {
                    const rec = currentStudentRecord();
                    if (rec && rec.sec) {
                        studentSec = rec.sec;
                    }
                }
                if (studentSec && studentSec !== '') {
                    filteredArr = arr.filter(n => !n.section || n.section === studentSec || n.section === 'All');
                    const normStuSec = normalizeSectionCompare(studentSec);
                    if (normStuSec) {
                        filteredArr = arr.filter(n => {
                            const normNSec = normalizeSectionCompare(n.section);
                            if (normNSec === 'ALL' && n.source === 'manual') return true;
                            return normNSec !== '' && normNSec === normStuSec;
                        });
                    } else {
                        filteredArr = [];
                    }
                }
            }

            if (filteredArr.length === 0) {
                el.innerHTML = '<div class="text-muted">No period notifications found for any upcoming days.</div>';
                return;
            }

                let rowsHtml = filteredArr.map((n, i) => {
                    const isLeave = n.source === 'leave';
                    const canRemove = (currentUserRole === 'ADMIN' || currentUserRole === 'FACULTY');

                    const secStr = n.section || (typeof currentSection !== 'undefined' ? currentSection : 'II CSE C') || '-';
                    let dayName = n.day;
                    if (!dayName) {
                        const daysArr = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                        const dObj = new Date(n.date);
                        if (!isNaN(dObj.getTime())) dayName = daysArr[dObj.getDay()];
                    }
                    const pIdx = parseInt(n.period) - 1;
                    let actualSubject = n.subject || n.reason || '-';
                    let actualFaculty = n.originalFaculty;

                    if (secStr !== '-' && dayName && timetableData[secStr] && timetableData[secStr][dayName] && timetableData[secStr][dayName][pIdx]) {
                        const slot = timetableData[secStr][dayName][pIdx];
                        if (!actualFaculty || actualFaculty === 'Unknown') actualFaculty = slot.faculty;
                        if (actualSubject === 'Substitution' || actualSubject === '-' || actualSubject.includes('Faculty/Admin changed')) {
                            actualSubject = slot.sub;
                        }
                    }

                    if (!actualFaculty || actualFaculty === '-') actualFaculty = 'Unknown/Vacant Faculty';

                    let facDisplay = '';
                    const staffLogin = n.staff && typeof buildGeneratedUsername === 'function' ? buildGeneratedUsername(n.staff) : '';
                    const staffDisp = n.staff ? `${n.staff} <br><small class="text-muted" style="font-size:0.7rem;">(ID: ${staffLogin})</small>` : '-';

                    if (actualFaculty === 'Unknown/Vacant Faculty') {
                        facDisplay = `<span class="text-success fw-bold">Period Handled By:<br>${staffDisp}</span>`;
                    } else if (isLeave) {
                        facDisplay = `<span class="text-danger fw-bold">${actualFaculty}<br><span class="badge bg-danger mt-1">On Leave</span></span>`;
                    } else if (n.source === 'substitution') {
                        facDisplay = `<span class="fw-bold">${actualFaculty}<br><span class="badge bg-warning text-dark mt-1">Period Substituted</span></span><br><i class="fa-solid fa-arrow-down text-warning my-1"></i><br><span class="text-success fw-bold">Substituted By:<br>${staffDisp}</span>`;
                    } else if (n.source === 'manual') {
                        facDisplay = `<strong>${staffDisp}</strong>`;
                    } else if (n.source === 'auto') {
                        facDisplay = `<span class="fw-bold">${actualFaculty}<br><span class="badge bg-info mt-1">Faculty Updated</span></span><br><i class="fa-solid fa-arrow-down text-info my-1"></i><br><span class="text-success fw-bold">Updated To:<br>${staffDisp}</span>`;
                    } else {
                        facDisplay = `<span class="fw-bold">${actualFaculty}</span><br><span class="text-success fw-bold">Handled By:<br>${staffDisp}</span>`;
                    }

                    let year = '-', dept = '-', sec = '-';
                    if (secStr !== '-' && secStr !== 'All') {
                        const parts = secStr.split(' ');
                        if (parts.length >= 3) {
                            year = parts[0];
                            sec = parts[parts.length - 1];
                            dept = parts.slice(1, -1).join(' ');
                        } else {
                            dept = secStr;
                        }
                    }

                    const btnHtml = canRemove ? `<button class="btn btn-sm btn-outline-danger" onclick="window.removePeriodNotification('${n._id || i}', ${n._id ? 'true' : 'false'})" title="Remove"><i class="fa-solid fa-trash"></i></button>` : '-';

                    // Use alert-style backgrounds for rows
                    const rowClass = isLeave ? 'table-danger' : (n.source === 'auto' ? 'table-warning' : 'table-info');

                    return `
        <tr class="align-middle">
            <td class="fw-bold">${n.day}<br><small class="text-muted">${n.date}</small></td>
            <td><strong>${n.period}</strong></td>
            <td>${actualSubject}</td>
            <td>${facDisplay}</td>
            <td>${dept}</td>
            <td>${year}</td>
            <td>${sec}</td>
            <td>${n.venue || '-'}</td>
            <td>${btnHtml}</td>
        </tr>`;
                }).join('');

                el.innerHTML = `
    <div class="table-responsive">
        <table class="table table-dark table-sm table-bordered text-center align-middle mb-0">
            <thead class="table-secondary text-dark">
                <tr>
                    <th>Day</th>
                    <th>Period</th>
                    <th>Subject</th>
                    <th>Faculty</th>
                    <th>Dept</th>
                    <th>Year</th>
                    <th>Section</th>
                    <th>Venue</th>
                    <th>Action</th>
                </tr>
            </thead>
            <tbody>
                ${rowsHtml}
            </tbody>
        </table>
    </div>`;
        }
            window.handlePeriodNotification = async function (e) {
                e.preventDefault(); if (!(currentUserRole === 'ADMIN' || currentUserRole === 'FACULTY')) return;
                const day = document.getElementById('pnDay').value;
                const notif = {
                    date: getDateForDayName(day),
                    day,
                    period: Number(document.getElementById('pnPeriod').value),
                    subject: document.getElementById('pnSubject').value.trim(),
                    department: document.getElementById('pnDepartment').value.trim(),
                    section: document.getElementById('pnYearSection').value.trim(),
                    venue: document.getElementById('pnVenue').value.trim(),
                    staff: document.getElementById('pnStaff').value.trim(),
                    source: 'manual'
                };
                await savePeriodNotificationToAPI(notif);
                e.target.reset();
                await renderPeriodNotifications();
                showToast('Notification Saved', 'The period notification has been saved and is visible to all users.');
            }
            window.removePeriodNotification = async function (id, isBackendId = false) {
                if (!(currentUserRole === 'ADMIN' || currentUserRole === 'FACULTY')) return;
                const a = purgeExpiredPeriodNotifications();
                let notifToDelete = null;

                if (isBackendId) {
                    notifToDelete = a.find(n => String(n._id) === String(id));
                } else {
                    notifToDelete = a[parseInt(id)];
                }

                if (notifToDelete) {
                    await deletePeriodNotificationFromAPI(notifToDelete);
                }
                await renderPeriodNotifications();
            }
            document.addEventListener('shown.bs.modal', e => { if (e.target.id === 'studentDayNotificationModal') renderPeriodNotifications(); });

            // Automatically create a student-only notification when Faculty/Admin changes
            // the faculty assigned to a particular period. It is valid for that date only.
            async function createFacultyChangeNotification(day, pIdx, originalSlot, updatedSlot, section) {
                if (!(currentUserRole === 'ADMIN' || currentUserRole === 'FACULTY')) return;
                const originalFaculty = (originalSlot && originalSlot.faculty || '').trim();
                const newFaculty = (updatedSlot && updatedSlot.faculty || '').trim();
                if (!originalFaculty || !newFaculty || originalFaculty === newFaculty) return;
                const date = getDateForDayName(day);
                const notif = {
                    date, day, period: pIdx + 1, section, originalFaculty, staff: newFaculty,
                    subject: 'Faculty/Admin changed the period assignment.', reason: 'Faculty/Admin changed the period assignment.', source: 'auto'
                };
                await savePeriodNotificationToAPI(notif);
            }

            // Toast Notification System
            function showToast(title, message, type) {
                document.getElementById('toastTitle').innerText = title;
                document.getElementById('toastBody').innerText = message;
                document.getElementById('toastTime').innerText = new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });

                const iconEl = document.getElementById('toastIcon');
                if (iconEl) {
                    const isError = type === 'error' || type === 'danger' || /\b(failed|denied|error|required|invalid)\b/i.test(String(title || ''));
                    const isInfo = type === 'info';
                    iconEl.className = isError
                        ? 'fa-solid fa-triangle-exclamation text-danger me-2'
                        : (isInfo ? 'fa-solid fa-circle-info text-info me-2' : 'fa-solid fa-circle-check text-success me-2');
                }

                const toastEl = document.getElementById('seceToast');
                const toast = new bootstrap.Toast(toastEl, { delay: 5000 });
                toast.show();
            }

            // Expose all functions to window
            window.normalizeNamePart = normalizeNamePart;
            window.buildGeneratedUsername = buildGeneratedUsername;
            window.buildClassAdvisorUsername = buildClassAdvisorUsername;
            window.getClassAdvisorPassword = getClassAdvisorPassword;
            window.buildGeneratedPassword = buildGeneratedPassword;
            window.isLowercaseAlnum = isLowercaseAlnum;
            window.getStoredPassword = getStoredPassword;
            window.isValidUsername = isValidUsername;
            window.usernameRuleText = usernameRuleText;
            window.openLoginForm = openLoginForm;
            window.backToRoleSelection = backToRoleSelection;
            window.toggleLoginPassword = toggleLoginPassword;
            window.handleRoleLogin = handleRoleLogin;
            window.logoutUser = logoutUser;
            window.openAccountSettingsModal = openAccountSettingsModal;
            window.handleAccountSettingsSubmit = handleAccountSettingsSubmit;
            window.updateForgotPasswordHint = updateForgotPasswordHint;
            window.invalidateRecoveryVerification = invalidateRecoveryVerification;
            window.togglePasswordVisibility = function (inputId, button) {
                const input = document.getElementById(inputId);
                if (!input || input.disabled) return;
                const isVisible = input.type === 'password';
                input.type = isVisible ? 'text' : 'password';
                button.setAttribute('aria-pressed', String(isVisible));
                button.setAttribute('aria-label', `${isVisible ? 'Hide' : 'Show'} ${inputId.includes('Confirm') ? 'confirmation password' : inputId.includes('Current') ? 'current password' : 'new password'}`);
                const icon = button.querySelector('i');
                if (icon) icon.className = isVisible ? 'fa-solid fa-eye-slash' : 'fa-solid fa-eye';
            };
            window.openForgotPasswordForLogin = openForgotPasswordForLogin;
            window.restoreLoginSession = restoreLoginSession;
            window.loadSavedStudents = loadSavedStudents;
            window.saveStudents = saveStudents;
            window.canManageStudents = canManageStudents;
            window.ensureStudentManagementAccess = ensureStudentManagementAccess;
            window.canManageSections = canManageSections;
            window.ensureSectionManagementAccess = ensureSectionManagementAccess;

            window.clearSavedStudents = clearSavedStudents;
            window.loadSavedTimetable = loadSavedTimetable;
            window.saveTimetableEdit = saveTimetableEdit;
            window.loadSections = loadSections;
            window.saveSections = saveSections;
            window.loadStaffDirectory = loadStaffDirectory;
            window.saveStaffDirectory = saveStaffDirectory;
            window.loadSubstitutions = loadSubstitutions;
            window.saveSubstitutions = saveSubstitutions;
            window.todayDateStr = todayDateStr;
            window.getTodayDayName = getTodayDayName;
            window.substitutionKey = substitutionKey;
            window.getSubstitutionFor = getSubstitutionFor;
            window.canManageSubstitutions = canManageSubstitutions;
            window.toggleSubstitutionUI = toggleSubstitutionUI;
            window.renderStaffAvailability = renderStaffAvailability;
            window.toggleStaffAvailability = toggleStaffAvailability;
            window.populateSubPeriodOptions = populateSubPeriodOptions;
            window.onSubPeriodChange = onSubPeriodChange;
            window.populateSubstituteFacultyOptions = populateSubstituteFacultyOptions;
            window.handleArrangeSubstitution = handleArrangeSubstitution;
            window.renderTodaysSubstitutions = renderTodaysSubstitutions;
            window.cancelSubstitution = cancelSubstitution;
            window.loadCoverageRequests = loadCoverageRequests;
            window.saveCoverageRequests = saveCoverageRequests;
            window.findTodaysPeriodsForStaff = findTodaysPeriodsForStaff;
            window.getMyStaffIdentity = getMyStaffIdentity;
            window.setMyStaffIdentity = setMyStaffIdentity;
            window.populateStaffIdentityDropdown = populateStaffIdentityDropdown;
            window.onStaffIdentityChange = onStaffIdentityChange;
            window.markMyselfOnLeave = markMyselfOnLeave;
            window.cancelMyLeave = cancelMyLeave;
            window.updateLeaveButtonState = updateLeaveButtonState;
            window.requestToCover = requestToCover;
            window.respondToCoverageRequest = respondToCoverageRequest;
            window.renderCoverageRequests = renderCoverageRequests;
            window.renderAdminLeaveNotifications = renderAdminLeaveNotifications;
            window.initSubstitutionModal = initSubstitutionModal;
            window.renderTimetableGrid = renderTimetableGrid;
            window.createCell = createCell;
            window.resetTimetableEdits = resetTimetableEdits;
            window.renderCourseRefTable = renderCourseRefTable;
            window.switchRole = switchRole;
            window.openEditPeriodModal = openEditPeriodModal;
            window.onSubjectSelectChange = onSubjectSelectChange;
            window.setAsWednesdayALT = setAsWednesdayALT;
            window.savePeriodChanges = savePeriodChanges;
            window.quickAssignWednesdayALT = quickAssignWednesdayALT;
            window.showTtPopup = function () {
                const wrapper = document.getElementById('ttPopupOverlayWrapper');
                if (wrapper) {
                    wrapper.classList.remove('d-none');
                    wrapper.classList.remove('tt-fullscreen-modal'); // ensure it's inline
                    const closeBtn = document.getElementById('closeTtPopupBtn');
                    if (closeBtn) closeBtn.classList.add('d-none');
                    if (typeof window.loadTimetableData === 'function') {
                        window.loadTimetableData().then(() => {
                            renderTimetableGrid();
                            renderCourseRefTable();
                        });
                    }
                    wrapper.scrollIntoView({ behavior: 'smooth', block: 'start' });
                }
            };
            window.closeTtPopup = function () {
                const wrapper = document.getElementById('ttPopupOverlayWrapper');
                const closeBtn = document.getElementById('closeTtPopupBtn');
                if (wrapper && closeBtn) {
                    wrapper.classList.remove('tt-fullscreen-modal');
                    closeBtn.classList.add('d-none');
                    const role = typeof getEffectiveRole === 'function' ? getEffectiveRole() : 'STUDENT';
                    if (role === 'STUDENT') {
                        wrapper.classList.add('d-none');
                    }
                }
            };

            // --- Add Students Management ---
            window.openManageStudentsModal = function () {
                loadRecentStudents();
            };

            window.parseStudentDisplayData = function (s) {
                let deptDisplay = s.dept || (s.department && (s.department.code || s.department.name)) || (typeof s.department === 'string' ? s.department : '-');
                let classDisplay = s.class || (typeof s.course === 'string' ? s.course : (s.course && (s.course.code || s.course.name))) || '-';
                let secDisplay = s.sec || (typeof s.section === 'string' ? s.section : (s.section && (s.section.sectionName || s.section.id))) || '-';
                let semDisplay = s.sem || s.semester || '-';

                if (secDisplay !== '-' && secDisplay.includes(' ')) {
                    const parts = secDisplay.split(' ').filter(p => p.trim());
                    if (parts.length >= 3) {
                        if (classDisplay === '-') classDisplay = parts[0];
                        if (deptDisplay === '-') deptDisplay = parts[1];
                        secDisplay = parts.slice(2).join(' ');
                    }
                }

                if (semDisplay === '-') {
                    if (classDisplay === 'I') semDisplay = '1';
                    else if (classDisplay === 'II') semDisplay = '3';
                    else if (classDisplay === 'III') semDisplay = '5';
                    else if (classDisplay === 'IV') semDisplay = '7';
                }

                return { deptDisplay, classDisplay, secDisplay, semDisplay };
            };

            async function loadRecentStudents() {
                try {
                    const res = await apiFetch('/api/students');
                    if (res.ok) {
                        const data = await res.json();

                        // Sync with main roster if API has data, otherwise keep local data
                        if (data && data.length > 0) {
                            studentsRoster = data.map(s => ({
                                id: s.id,
                                roll: s.registerNumber,
                                registerNumber: s.registerNumber,
                                rollNumber: s.rollNumber || '',
                                name: _getStudentDisplayName(s),
                                firstName: s.firstName,
                                lastName: s.lastName,
                                sec: s.section ? (s.section.sectionName || s.section.id) : '',
                                section: s.section,
                                email: s.email,
                                collegeEmail: s.collegeEmail,
                                phone: s.phone,
                                parentPhone1: s.parentPhone1,
                                parentPhone2: s.parentPhone2,
                                residentType: s.residentType,
                                hostelBlock: s.hostelBlock,
                                roomNumber: s.roomNumber,
                                username: s.user ? s.user.username : '',
                                semester: s.semester,
                                department: s.department,
                                course: s.course
                            }));
                            window.studentsRoster = studentsRoster;
                            saveStudents();
                        }

                        renderStudentsRoster();
                        if (typeof window.refreshPublishClassFilesCatalog === 'function') {
                            window.refreshPublishClassFilesCatalog();
                        }

                        const list = document.getElementById('manageStudentsList');
                        if (list) {
                            list.innerHTML = '';
                            const displayData = data.length > 0 ? data : (window.studentsRoster || []);
                            if (displayData.length === 0) {
                                list.innerHTML = '<tr><td colspan="15" class="text-center text-muted py-2">No students added yet.</td></tr>';
                                return;
                            }
                            [...displayData].reverse().forEach((s, idx) => {
                                const tr = document.createElement('tr');
                                const roll = s.registerNumber || s.roll || '-';
                                const stuRollNo = s.rollNumber || '-';
                                const name = _getStudentDisplayName(s);

                                // Extract dept, class, sec, sem from existing objects if available
                                let deptDisplay = '-', classDisplay = '-', secDisplay = '-', semDisplay = '-';
                                if (window.parseStudentDisplayData && s.registerNumber) {
                                    const pd = window.parseStudentDisplayData(s);
                                    deptDisplay = pd.deptDisplay; classDisplay = pd.classDisplay; secDisplay = pd.secDisplay; semDisplay = pd.semDisplay;
                                } else {
                                    secDisplay = s.section ? (s.section.sectionName || s.section.name) : (s.sec || '-');
                                    if (secDisplay && secDisplay !== '-') {
                                        const parts = secDisplay.split(' ');
                                        if (parts.length >= 3) {
                                            classDisplay = parts[0];
                                            deptDisplay = parts[1];
                                            secDisplay = parts.slice(2).join(' ');
                                        }
                                    }
                                }

                                tr.innerHTML = `
                    <td class="text-muted">${idx + 1}</td>
                    <td><code class="text-warning fw-bold">${escapeHtml(roll)}</code></td>
                    <td>${escapeHtml(stuRollNo)}</td>
                    <td><strong>${escapeHtml(name)}</strong></td>
                    <td><small>${escapeHtml(s.email || '-')}</small></td>
                    <td><small>${escapeHtml(s.collegeEmail || '-')}</small></td>
                    <td>${escapeHtml(s.phone || '-')}</td>
                    <td>${escapeHtml(s.parentPhone1 || '-')}</td>
                    <td>${escapeHtml(s.parentPhone2 || '-')}</td>
                    <td><span class="badge bg-primary">${escapeHtml(deptDisplay)}</span></td>
                    <td><small>${escapeHtml(classDisplay)}</small></td>
                    <td><span class="badge bg-secondary">${escapeHtml(secDisplay)}</span></td>
                    <td class="text-center">${escapeHtml(s.semester || semDisplay)}</td>
                    <td><small>${escapeHtml(s.residentType || '-')}</small></td>
                    <td class="text-center" style="position: sticky; right: 0; z-index: 2; background-color: #212529;">
                        <button class="btn btn-sm btn-outline-warning me-1" onclick="window.editPersistentStudent(${s.id || `'${roll}'`})" title="Edit student"><i class="fa-solid fa-pen"></i></button>
                        <button class="btn btn-sm btn-outline-danger" onclick="window.deletePersistentStudent(${s.id || `'${roll}'`})" title="Delete student"><i class="fa-solid fa-trash"></i></button>
                    </td>
                `;
                                list.appendChild(tr);
                            });
                        }
                    }
                } catch (err) {
                    console.error(err);
                    const list = document.getElementById('manageStudentsList');
                    if (list) list.innerHTML = '<tr><td colspan="15" class="text-center text-danger py-2">Error loading students.</td></tr>';
                }
            }

            window._credDataCache = [];
            window._credCurrentRole = 'STUDENT';

            window.renderCredentialsList = async function () {
                const tbody = document.getElementById('credentialsTableBody');
                if (!tbody) return;
                tbody.innerHTML = '<tr><td colSpan="6" class="text-center text-muted py-4"><span class="spinner-border spinner-border-sm me-2"></span>Loading credentials...</td></tr>';

                try {
                    const token = localStorage.getItem('jwt_token') || '';
                    const headers = token ? { 'Authorization': 'Bearer ' + token } : {};

                    // Fetch all data in parallel
                    const [credRes, studentRes, teacherRes] = await Promise.all([
                        fetch('/api/admin/credentials', { headers }),
                        fetch('/api/students', { headers }),
                        fetch('/api/teachers', { headers })
                    ]);

                    let creds = [];
                    let students = [];
                    let teachers = [];

                    let debugStatus = `credRes: ${credRes.status} ${credRes.statusText}`;
                    if (credRes.ok && studentRes.ok && teacherRes.ok) {
                        creds = await credRes.json();
                        students = await studentRes.json();
                        teachers = await teacherRes.json();
                    } else {
                        console.warn("Backend unavailable or failed. Using local storage data.");
                        studentsRoster.forEach(s => {
                            const uname = s.username || (s.roll ? s.roll.toLowerCase() : '');
                            creds.push({
                                username: uname,
                                role: 'STUDENT',
                                rawPassword: getStoredPassword(uname) || getStudentPassword(s),
                                active: 'true'
                            });
                        });
                        staffDirectory.forEach(t => {
                            const u = buildGeneratedUsername('FACULTY', t.name);
                            creds.push({
                                username: u,
                                role: 'FACULTY',
                                rawPassword: getStoredPassword(u) || buildGeneratedPassword('FACULTY', u),
                                active: 'true'
                            });
                        });
                        students = studentsRoster;
                        teachers = staffDirectory;
                    }

                    window._debugFetchStatus = debugStatus;

                    // Enhance credentials with extra info
                    window._credDataCache = creds.map(c => {
                        const extra = { name: '-', sectionDept: '-', isAdvisor: false };
                        if (c.role === 'ROLE_STUDENT' || c.role === 'STUDENT') {
                            const s = students.find(x => (x.user && x.user.username === c.username) || x.username === c.username || x.registerNumber?.toLowerCase() === c.username || (x.roll && x.roll.toLowerCase() === c.username));
                            if (s) {
                                extra.name = s.name || s.studentName || s.firstName || '-';
                                extra.sectionDept = s.section ? s.section.sectionName : (s.department ? s.department.name : (s.sec || '-'));
                                extra.entityId = s.id || s.registerNumber || s.roll || `'${s.roll}'`;
                            }
                        } else if (c.role === 'ROLE_FACULTY' || c.role === 'FACULTY') {
                            const t = teachers.find(x => (x.user && x.user.username === c.username) || x.username === c.username || buildGeneratedUsername('FACULTY', x.name) === c.username);
                            if (t) {
                                extra.name = t.displayName || t.name || t.firstName || '-';
                                extra.sectionDept = t.department ? (t.department.name || t.department) : (t.dept || '-');
                                extra.entityId = t.id || t.employeeId || `'${t.name}'`;
                                if (t.classAdvisorFor && t.classAdvisorFor.trim() !== '') {
                                    extra.isAdvisor = true;
                                }
                            }
                        }
                        return { ...c, ...extra };
                    });

                    // Switch to the default tab
                    window.switchCredTab('STUDENT');

                } catch (e) {
                    tbody.innerHTML = '<tr><td colSpan="6" class="text-center text-danger py-4">Error loading data.</td></tr>';
                }
            };

            window.switchCredTab = function (roleType) {
                window._credCurrentRole = roleType;
                document.getElementById('credTabStudents')?.classList.remove('active', 'text-white', 'text-dark');
                document.getElementById('credTabFaculty')?.classList.remove('active', 'text-white', 'text-dark');
                document.getElementById('credTabAdvisor')?.classList.remove('active', 'text-white', 'text-dark');

                // reset unselected to their normal colors
                document.getElementById('credTabStudents')?.classList.add('text-info');
                document.getElementById('credTabFaculty')?.classList.add('text-info');
                document.getElementById('credTabAdvisor')?.classList.add('text-warning');

                if (roleType === 'STUDENT') {
                    const el = document.getElementById('credTabStudents');
                    el?.classList.remove('text-info');
                    el?.classList.add('active', 'text-dark', 'fw-bold');
                } else if (roleType === 'FACULTY') {
                    const el = document.getElementById('credTabFaculty');
                    el?.classList.remove('text-info');
                    el?.classList.add('active', 'text-dark', 'fw-bold');
                } else if (roleType === 'CLASS_ADVISOR') {
                    const el = document.getElementById('credTabAdvisor');
                    el?.classList.remove('text-warning');
                    el?.classList.add('active', 'text-dark', 'fw-bold');
                }

                window.filterCredentials();
            };

            window.filterCredentials = function () {
                const tbody = document.getElementById('credentialsTableBody');
                if (!tbody || !window._credDataCache) return;

                const input = document.getElementById('credSearchInput');
                const query = input ? input.value.toLowerCase().trim() : '';

                // Filter by role
                let filtered = window._credDataCache.filter(c => {
                    if (window._credCurrentRole === 'STUDENT') return c.role === 'ROLE_STUDENT' || c.role === 'STUDENT';
                    if (window._credCurrentRole === 'FACULTY') return c.role === 'ROLE_FACULTY' || c.role === 'FACULTY';
                    if (window._credCurrentRole === 'CLASS_ADVISOR') return (c.role === 'ROLE_FACULTY' || c.role === 'FACULTY') && c.isAdvisor;
                    return false;
                });

                // Filter by query
                if (query) {
                    filtered = filtered.filter(c =>
                        (c.username && c.username.toLowerCase().includes(query)) ||
                        (c.name && c.name.toLowerCase().includes(query)) ||
                        (c.sectionDept && c.sectionDept.toLowerCase().includes(query))
                    );
                }

                if (filtered.length === 0) {
                    tbody.innerHTML = '<tr><td colSpan="7" class="text-center text-muted py-4">No matching credentials found.</td></tr>';
                    return;
                }

                tbody.innerHTML = filtered.map((c, idx) => `
        <tr>
            <td>${idx + 1}</td>
            <td class="fw-bold text-info">${c.username}</td>
            <td>${c.name}</td>
            <td>${c.sectionDept}</td>
            <td class="font-monospace text-warning">${c.rawPassword}</td>
            <td>${c.active === 'true' ? '<span class="badge bg-success">Active</span>' : '<span class="badge bg-danger">Inactive</span>'}</td>
            <td>
                <div class="btn-group">
                    <button class="btn btn-sm btn-outline-warning py-0 px-2" onclick="window.adminResetPassword('${c.username}')" title="Reset Password">
                        <i class="fa-solid fa-key"></i> Reset
                    </button>
                    ${c.role === 'ROLE_STUDENT' ? `
                    <button class="btn btn-sm btn-outline-info py-0 px-2" onclick="window.editPersistentStudent(${typeof c.entityId === 'string' ? `'${c.entityId}'` : (c.entityId || `'${c.username}'`)})" title="Edit Student">
                        <i class="fa-solid fa-pen"></i> Edit
                    </button>
                    <button class="btn btn-sm btn-outline-danger py-0 px-2" onclick="window.deletePersistentStudent(${typeof c.entityId === 'string' ? `'${c.entityId}'` : (c.entityId || `'${c.username}'`)})" title="Delete Student">
                        <i class="fa-solid fa-trash"></i> Delete
                    </button>
                    ` : ''}
                    ${c.role === 'ROLE_FACULTY' ? `
                    <button class="btn btn-sm btn-outline-info py-0 px-2" onclick="window.editPersistentFaculty(${typeof c.entityId === 'string' ? `'${c.entityId}'` : (c.entityId || `'${c.username}'`)})" title="Edit Faculty">
                        <i class="fa-solid fa-pen"></i> Edit
                    </button>
                    <button class="btn btn-sm btn-outline-danger py-0 px-2" onclick="window.deletePersistentFaculty(${typeof c.entityId === 'string' ? `'${c.entityId}'` : (c.entityId || `'${c.username}'`)})" title="Delete Faculty">
                        <i class="fa-solid fa-trash"></i> Delete
                    </button>
                    ` : ''}
                </div>
            </td>
        </tr>
    `).join('');
            };

            window.adminResetPassword = function (username) {
                document.getElementById('resetPasswordUsername').textContent = username;
                document.getElementById('resetPasswordUsernameInput').value = username;
                document.getElementById('adminNewPassword').value = '';
                const modal = new bootstrap.Modal(document.getElementById('adminResetPasswordModal'));
                modal.show();
            };

            window.adminSubmitResetPassword = async function () {
                const username = document.getElementById('resetPasswordUsernameInput').value;
                const newPassword = document.getElementById('adminNewPassword').value;

                if (!newPassword || newPassword.length < 6) {
                    showToast('Password must be at least 6 characters long.', 'danger');
                    return;
                }

                try {
                    const token = localStorage.getItem('jwt_token') || '';
                    const res = await fetch('/api/admin/credentials/reset', {
                        method: 'POST',
                        headers: {
                            'Authorization': 'Bearer ' + token,
                            'Content-Type': 'application/json'
                        },
                        body: JSON.stringify({ username, newPassword })
                    });

                    if (res.ok) {
                        showToast('Password reset successfully!', 'success');
                        const modalEl = document.getElementById('adminResetPasswordModal');
                        const modal = bootstrap.Modal.getInstance(modalEl);
                        if (modal) modal.hide();

                        // Reload credentials to show updated password
                        window.renderCredentialsList();
                    } else {
                        const data = await res.json();
                        showToast(data.error || 'Failed to reset password', 'danger');
                    }
                } catch (e) {
                    showToast('Network error while resetting password', 'danger');
                }
            };

            window.renderAdminFacultyDetails = async function () {
                const tbody = document.getElementById('adminFacultyDetailsBody');
                if (!tbody) return;
                tbody.innerHTML = '<tr><td colSpan="8" class="text-center text-muted py-4"><span class="spinner-border spinner-border-sm me-2"></span>Loading faculty data...</td></tr>';

                try {
                    const token = localStorage.getItem('jwt_token') || '';
                    const headers = token ? { 'Authorization': 'Bearer ' + token } : {};
                    const res = await fetch('/api/teachers', { headers });
                    if (res.ok) {
                        window._allAdminFacultyCache = await res.json();
                        window.lastLoadedFaculty = window._allAdminFacultyCache;
                        window._renderAdminFacultyTable(window._allAdminFacultyCache);
                    } else {
                        tbody.innerHTML = '<tr><td colSpan="8" class="text-center text-danger py-4">Failed to load faculty details.</td></tr>';
                    }
                } catch (e) {
                    tbody.innerHTML = '<tr><td colSpan="8" class="text-center text-danger py-4">Error connecting to server.</td></tr>';
                }
            };

            window.searchAdminFacultyDetails = function () {
                const input = document.getElementById('adminFacultySearchInput');
                if (!input || !window._allAdminFacultyCache) return;
                const query = input.value.toLowerCase().trim();
                if (!query) {
                    window._renderAdminFacultyTable(window._allAdminFacultyCache);
                    return;
                }
                const filtered = window._allAdminFacultyCache.filter(f => {
                    return (f.name && f.name.toLowerCase().includes(query)) ||
                        (f.collegeEmail && f.collegeEmail.toLowerCase().includes(query)) ||
                        (f.user && f.user.username && f.user.username.toLowerCase().includes(query)) ||
                        (f.displayName && f.displayName.toLowerCase().includes(query)) ||
                        (f.department && f.department.name && f.department.name.toLowerCase().includes(query));
                });
                window._renderAdminFacultyTable(filtered);
            };

            window._renderAdminFacultyTable = function (facultyList) {
                const tbody = document.getElementById('adminFacultyDetailsBody');
                if (!tbody) return;
                if (!facultyList || facultyList.length === 0) {
                    tbody.innerHTML = '<tr><td colSpan="5" class="text-center text-muted py-4"><i class="fa-solid fa-folder-open mb-2 fs-3 d-block text-secondary"></i>No faculty found.</td></tr>';
                    return;
                }
                tbody.innerHTML = facultyList.map(t => {
                    const dept = t.department ? (t.department.name || t.department) : (t.dept || '-');
                    const name = _getFacultyDisplayName(t);
                    const designation = String(t.designation || '').trim();
                    return `
            <tr>
                <td class="align-middle">
                    <div class="d-flex flex-column align-items-center justify-content-center h-100">
                        <span class="fw-bold text-info" style="font-size: 1.05rem;">${escapeHtml(name)}</span>
                        ${designation ? `<small class="text-warning mt-1">${escapeHtml(designation)}</small>` : ''}
                        <span class="badge bg-secondary mt-1">${escapeHtml(t.employeeId || 'No ID')}</span>
                    </div>
                </td>
                <td class="align-middle">
                    <div class="d-flex flex-column justify-content-center h-100">
                        <span class="fw-bold text-warning" title="Department"><i class="fa-solid fa-building-columns me-1 text-warning opacity-75" style="font-size:0.75rem;"></i>${escapeHtml(dept)}</span>
                        <span class="text-info small mt-1" title="Subject Handling"><i class="fa-solid fa-book me-1" style="font-size:0.75rem;"></i>${escapeHtml(t.subjectHandling || 'N/A')}</span>
                    </div>
                </td>
                <td>
                    <div class="d-flex flex-column gap-1 text-start align-items-start justify-content-center h-100 ps-3">
                        <span class="small" title="College Email"><i class="fa-solid fa-envelope text-primary me-2"></i>${escapeHtml(t.collegeEmail || '-')}</span>
                    </div>
                </td>
                <td>
                    <div class="d-flex flex-column gap-1 text-start align-items-start justify-content-center h-100 ps-3">
                        <span class="small" title="Primary Mobile"><i class="fa-solid fa-phone text-success me-2"></i>${t.phone1 || t.phone || '-'}</span>
                        ${t.phone2 ? `<span class="small text-muted" title="Secondary Mobile"><i class="fa-solid fa-mobile-screen me-2"></i>${t.phone2}</span>` : ''}
                    </div>
                </td>
                <td class="align-middle">
                    <div class="d-flex gap-2 justify-content-center">
                        <button class="btn btn-sm btn-outline-warning py-1 px-2" onclick="editPersistentFaculty(${t.id || `'${t.name}'`})" title="Edit Faculty">
                            <i class="fa-solid fa-pen-to-square"></i>
                        </button>
                        <button class="btn btn-sm btn-outline-danger py-1 px-2" onclick="deletePersistentFaculty(${t.id || `'${t.name}'`})" title="Delete Faculty">
                            <i class="fa-solid fa-trash-can"></i>
                        </button>
                    </div>
                </td>
            </tr>
        `;
                }).join('');
            };

            window.loadAdminFullFaculty = async function () {
                const adminBody = document.getElementById('adminViewFacultyBody');

                try {
                    const res = await apiFetch('/api/teachers');
                    if (res.ok) {
                        const data = await res.json();

                        const renderRows = () => {
                            const displayData = data.length > 0 ? data : (window.staffDirectory || []);
                            window.lastLoadedFaculty = displayData; // Save for editing
                            if (displayData.length === 0) return '<tr><td colspan="9" class="text-center text-muted">No faculty records found.</td></tr>';
                            return displayData.map(t => `
                    <tr>
                        <td>${escapeHtml(t.employeeId || '-')}</td>
                        <td>${escapeHtml(_getFacultyDisplayName(t))}</td>
                        <td>${escapeHtml(t.designation || '-')}</td>
                        <td>${escapeHtml(t.department ? (t.department.name || t.department) : (t.dept || '-'))}</td>
                        <td>${escapeHtml(t.subjectHandling || '-')}</td>
                        <td>${escapeHtml(t.collegeEmail || '-')}</td>
                        <td>${escapeHtml(t.phone1 || t.phone || '-')}</td>
                        <td>${escapeHtml(t.phone2 || '-')}</td>
                        <td>
                            <div class="d-flex gap-1 justify-content-center">
                                <button class="btn btn-sm btn-outline-warning py-0 px-1" onclick="editPersistentFaculty(${t.id || `'${t.name}'`})" title="Edit"><i class="fa-solid fa-pen"></i></button>
                                <button class="btn btn-sm btn-outline-danger py-0 px-1" onclick="deletePersistentFaculty(${t.id || `'${t.name}'`})" title="Delete"><i class="fa-solid fa-trash"></i></button>
                            </div>
                        </td>
                    </tr>
                `).join('');
                        };

                        if (adminBody) adminBody.innerHTML = renderRows();
                    }
                } catch (err) {
                    if (adminBody) adminBody.innerHTML = '<tr><td colspan="9" class="text-center text-danger">Error loading faculty details.</td></tr>';
                }
            };

            window.editPersistentFaculty = function (id) {
                if (!window.lastLoadedFaculty) return;
                const t = window.lastLoadedFaculty.find(f => f.id === id || f.name === id);
                if (!t) return;

                try {
                    const m1 = bootstrap.Modal.getInstance(document.getElementById('adminFacultyDetailsModal'));
                    if (m1) m1.hide();
                    const m2 = bootstrap.Modal.getInstance(document.getElementById('adminViewFacultyModal'));
                    if (m2) m2.hide();
                    const m3 = bootstrap.Modal.getInstance(document.getElementById('manageFacultyModal'));
                    if (m3) m3.hide();
                } catch (e) { }

                window.currentEditFacultyDepartment = t.department;

                const resolvedName = _getFacultyDisplayName(t);
                document.getElementById('editFacultyId').value = t.id || '';
                document.getElementById('editFacultyEmpId').value = t.employeeId || '';
                document.getElementById('editFacultyFirstName').value = resolvedName === '-' ? '' : resolvedName;
                const editDesigEl = document.getElementById('editFacultyDesignation');
                if (editDesigEl) editDesigEl.value = t.designation || '';
                document.getElementById('editFacultyDept').value = t.department ? (t.department.name || t.department) : (t.dept || '');
                document.getElementById('editFacultySubject').value = t.subjectHandling || '';
                document.getElementById('editFacultyCollegeEmail').value = t.collegeEmail || '';
                document.getElementById('editFacultyPhone1').value = t.phone1 || t.phone || '';
                document.getElementById('editFacultyPhone2').value = t.phone2 || '';

                const modal = new bootstrap.Modal(document.getElementById('editFacultyModal'));
                modal.show();
            };

            window.saveEditFaculty = async function () {
                const id = document.getElementById('editFacultyId').value;
                if (!id) {
                    alert("Cannot update faculty without an ID.");
                    return;
                }

                const deptInput = document.getElementById('editFacultyDept').value.trim();
                let deptObj = window.currentEditFacultyDepartment;
                if (typeof deptObj === 'string' || !deptObj) {
                    deptObj = { name: deptInput };
                } else {
                    deptObj = { ...deptObj, name: deptInput };
                }

                const payload = {
                    employeeId: document.getElementById('editFacultyEmpId').value.trim(),
                    firstName: document.getElementById('editFacultyFirstName').value.trim(),
                    lastName: '',
                    designation: (document.getElementById('editFacultyDesignation')?.value || '').trim(),
                    department: deptObj,
                    subjectHandling: document.getElementById('editFacultySubject').value.trim(),
                    collegeEmail: document.getElementById('editFacultyCollegeEmail').value.trim(),
                    phone1: document.getElementById('editFacultyPhone1').value.trim(),
                    phone2: document.getElementById('editFacultyPhone2').value.trim()
                };

                try {
                    const res = await apiFetch(`/api/teachers/${id}`, {
                        method: 'PUT',
                        headers: { 'Content-Type': 'application/json' },
                        body: JSON.stringify(payload)
                    });

                    if (res.ok) {
                        showToast('Success', 'Faculty details updated successfully.', 'success');
                        const m = bootstrap.Modal.getInstance(document.getElementById('editFacultyModal'));
                        if (m) m.hide();

                        // Refresh data from backend
                        if (window.loadAdminFullFaculty) await window.loadAdminFullFaculty();

                        // Re-open search modal and trigger search to show updated changes
                        try {
                            const adminFacModal = new bootstrap.Modal(document.getElementById('adminFacultyDetailsModal'));
                            adminFacModal.show();
                            if (window.searchAdminFacultyDetails) window.searchAdminFacultyDetails();
                        } catch (e) { }
                    } else {
                        alert('Failed to update faculty details. ' + await res.text());
                    }
                } catch (err) {
                    console.error(err);
                    alert('An error occurred while updating.');
                }
            };


            window.deletePersistentFaculty = async function (id) {
                if (!confirm('Are you sure you want to delete this faculty member?')) return;
                try {
                    const url = typeof id === 'string' ? `/api/auth/user/${id}` : `/api/teachers/${id}`;
                    const res = await apiFetch(url, { method: 'DELETE' });
                    if (res.ok) {
                        alert('Faculty deleted.');
                        if (window.loadAdminFullFaculty) loadAdminFullFaculty();
                        if (window.renderAdminFacultyDetails) renderAdminFacultyDetails();
                        if (window.renderCredentialsList && document.getElementById('viewCredentialsModal')?.classList.contains('show')) {
                            window.renderCredentialsList();
                        }
                    } else {
                        alert('Failed to delete faculty.');
                    }
                } catch (err) {
                    console.error(err);
                }
            };

            document.getElementById('adminViewFacultyModal')?.addEventListener('show.bs.modal', () => {
                loadAdminFullFaculty();
            });

            document.getElementById('manageFacultyModal')?.addEventListener('show.bs.modal', () => {
                loadAdminFullFaculty();
            });

            document.getElementById('manageStudentsModal')?.addEventListener('show.bs.modal', () => {
                loadRecentStudents();
                populateStudentFormDataLists();
            });

            document.getElementById('manageRosterModal')?.addEventListener('show.bs.modal', () => {
                loadRecentStudents();
            });

            // Populate Department, Course & Section datalists from the API
            async function populateStudentFormDataLists() {
                // --- Departments ---
                try {
                    const deptDatalist = document.getElementById('deptDatalist');
                    if (deptDatalist && deptDatalist.options.length === 0) {
                        const res = await apiFetch('/api/departments');
                        if (res.ok) {
                            const depts = await res.json();
                            deptDatalist.innerHTML = depts
                                .map(d => `<option value="${d.code || d.name}">${d.name}</option>`)
                                .join('');
                        }
                    }
                } catch (e) { console.error('Failed to load departments', e); }

                // --- Sections ---
                try {
                    const secDatalist = document.getElementById('sectionDatalist');
                    if (secDatalist && secDatalist.options.length === 0) {
                        const res = await apiFetch('/api/sections');
                        if (res.ok) {
                            const sections = await res.json();
                            secDatalist.innerHTML = sections
                                .map(s => `<option value="${s.sectionName}">${s.sectionName}</option>`)
                                .join('');

                            // Also populate courses from sections (unique course names)
                            const courseDatalist = document.getElementById('courseDatalist');
                            if (courseDatalist) {
                                const uniqueCourses = [...new Map(
                                    sections
                                        .filter(s => s.course)
                                        .map(s => [s.course.code || s.course.name, s.course])
                                ).values()];
                                courseDatalist.innerHTML = uniqueCourses
                                    .map(c => `<option value="${c.code || c.name}">${c.name}</option>`)
                                    .join('');
                            }
                        }
                    }
                } catch (e) { console.error('Failed to load sections', e); }
            }

            window.submitManageStudentForm = async function (e) {
                const fName = document.getElementById('msFirstName').value;
                const rollNoInput = document.getElementById('msLastName').value;
                const regNo = document.getElementById('msRegNo').value.replace(/\D/g, '').slice(0, 12);
                const email = document.getElementById('msEmail').value;
                const collegeEmail = document.getElementById('msCollegeEmail').value;
                const phone = document.getElementById('msPhone').value;
                const parentPhone1 = document.getElementById('msParentPhone1').value;
                const parentPhone2 = document.getElementById('msParentPhone2').value;
                const deptId = document.getElementById('msDept').value;
                const courseId = document.getElementById('msCourse').value;
                const secId = document.getElementById('msSection').value;
                const semester = document.getElementById('msSemester').value;
                const residentType = document.getElementById('msResidentType').value;

                const alertBox = document.getElementById('manageStudentsAlert');
                alertBox.classList.remove('d-none', 'alert-success', 'alert-danger');

                if (!/^\d{12}$/.test(regNo)) {
                    alertBox.classList.add('alert-danger');
                    alertBox.innerText = 'Register Number must be a 12-digit integer number.';
                    return;
                }

                const firstName = fName.trim();
                const lastName = '';
                const rollNumber = rollNoInput.trim();

                const deptCourseMap = {
                    'CSE': 'BTECH-CSE',
                    'IT': 'BTECH-IT',
                    'AI&DS': 'BTECH-AIDS',
                    'AI&ML': 'BTECH-AIML',
                    'ECE': 'BTECH-ECE'
                };
                const actualCourseId = deptCourseMap[deptId] || 'BTECH-' + deptId;
                const fullSectionName = buildCanonicalStudentSection(courseId, deptId, secId, semester);

                const payload = {
                    firstName: firstName,
                    lastName: lastName,
                    rollNumber: rollNumber,
                    registerNumber: regNo,
                    email: email || collegeEmail,
                    collegeEmail: collegeEmail,
                    phone: phone,
                    parentPhone1: parentPhone1,
                    parentPhone2: parentPhone2 || null,
                    residentType: residentType,
                    semester: parseInt(semester),
                    department: { name: deptId },
                    course: { name: actualCourseId },
                    section: { sectionName: fullSectionName }
                };

                try {
                    const res = await apiFetch('/api/students', {
                        method: 'POST',
                        body: JSON.stringify(payload)
                    });
                    if (res.ok) {
                        alertBox.classList.add('alert-success');
                        alertBox.innerText = 'Student added successfully!';
                        document.getElementById('manageStudentsForm').reset();
                        loadRecentStudents();
                    } else {
                        const errText = await res.text();
                        alertBox.classList.add('alert-danger');
                        alertBox.innerText = errText || 'Failed to add student. Please check the details and try again.';
                    }
                } catch (err) {
                    alertBox.classList.add('alert-danger');
                    alertBox.innerText = 'Error connecting to server.';
                }
            };

            window.submitAddFacultyForm = async function (e) {
                e.preventDefault();
                const fullName = document.getElementById('mfFirstName').value.trim();
                const designation = (document.getElementById('mfDesignation')?.value || '').trim();
                const facultyId = document.getElementById('mfLastName').value.trim();
                const collegeEmail = document.getElementById('mfCollegeEmail').value.trim();
                const phone1 = document.getElementById('mfPhone1').value.trim();
                const phone2 = document.getElementById('mfPhone2').value.trim();
                const dept = document.getElementById('mfDept').value.trim();
                const subject = document.getElementById('mfSubjectHandling').value.trim();
                const alertBox = document.getElementById('manageFacultyAlert');

                if (!fullName || !designation || !facultyId) {
                    if (alertBox) {
                        alertBox.classList.remove('d-none', 'alert-success');
                        alertBox.classList.add('alert-danger');
                        alertBox.innerText = 'Name, Designation, and Faculty ID are required.';
                    }
                    return;
                }

                const payload = {
                    employeeId: facultyId,
                    firstName: fullName,
                    lastName: '',
                    designation: designation,
                    collegeEmail: collegeEmail,
                    phone1: phone1,
                    phone2: phone2,
                    subjectHandling: subject,
                    department: { code: dept }
                };

                try {
                    alertBox.classList.remove('d-none', 'alert-success', 'alert-danger');
                    alertBox.innerText = 'Adding faculty...';

                    const res = await apiFetch('/api/teachers', {
                        method: 'POST',
                        body: JSON.stringify(payload)
                    });
                    if (res.ok) {
                        alertBox.classList.add('alert-success');
                        alertBox.innerText = 'Faculty member added successfully! User account provisioned.';
                        document.getElementById('manageFacultyForm').reset();

                        // Refresh tables to show the new data
                        if (window.renderAdminFacultyDetails) window.renderAdminFacultyDetails();
                        if (window.renderCredentialsList) window.renderCredentialsList();
                        if (window.loadAdminFullFaculty) window.loadAdminFullFaculty();

                        setTimeout(() => alertBox.classList.add('d-none'), 5000);
                    } else {
                        let msg = 'Failed to add faculty member.';
                        try {
                            const errJson = await res.json();
                            if (errJson && errJson.error) msg = errJson.error;
                        } catch (_) {
                            const txt = await res.text().catch(() => '');
                            if (txt) msg = txt;
                        }
                        alertBox.classList.add('alert-danger');
                        alertBox.innerText = msg;
                    }
                } catch (err) {
                    alertBox.classList.add('alert-danger');
                    alertBox.innerText = 'Error connecting to server.';
                }
            };

            window.deletePersistentStudent = async function (id) {
                if (!confirm('Are you sure you want to delete this student permanently?')) return;
                try {
                    const url = typeof id === 'string' ? `/api/auth/user/${id}` : `/api/students/${id}`;
                    const res = await apiFetch(url, { method: 'DELETE' });
                    if (res.ok) {
                        alert('Student deleted.');
                        if (typeof id !== 'string') {
                            loadRecentStudents();
                            const idx = studentsRoster.findIndex(st => st.id === id);
                            if (idx !== -1) {
                                studentsRoster.splice(idx, 1);
                                saveStudents();
                            }
                            renderStudentsRoster();
                            // Refresh Class Advisor Modal if open
                            if (document.getElementById('studentDetailsOnlyBody')) {
                                const sec = document.getElementById('classAdvisorClassSelect')?.value;
                                if (sec) openClassAdvisorModal(sec);
                            }
                        }
                        if (window.renderCredentialsList && document.getElementById('viewCredentialsModal')?.classList.contains('show')) {
                            window.renderCredentialsList();
                        }
                    } else {
                        alert('Failed to delete student.');
                    }
                } catch (err) {
                    alert('Error connecting to server.');
                }
            };
            window.onFilterChange = onFilterChange;
            window.currentStudentRecord = currentStudentRecord;
            window.maskStudentPhone = maskStudentPhone;
            window.renderStudentsRoster = renderStudentsRoster;
            window.saveFacultyEmail = saveFacultyEmail;
            window.toggleAddStudentForm = toggleAddStudentForm;
            window.handleAddStudent = handleAddStudent;
            window.removeStudent = removeStudent;
            window.populateSectionSelects = populateSectionSelects;
            window.renderSectionsList = renderSectionsList;
            window.handleAddSection = handleAddSection;
            window.removeSection = removeSection;
            window.handleClassAdvisorLogin = handleClassAdvisorLogin;
            window.renderClassAdvisorStudents = renderClassAdvisorStudents;
            window.openStudentDetailsModal = openStudentDetailsModal;
            window.openAddStudentFromDetails = openAddStudentFromDetails;
            window.removeStudentDetails = removeStudentDetails;
            window.openStudentProfileModal = openStudentProfileModal;
            window.adminOnly = adminOnly;
            window.loadAdminResources = loadAdminResources;
            window.saveAdminResources = saveAdminResources;
            window.mergeCustomSubjectsIntoCourseList = mergeCustomSubjectsIntoCourseList;
            window.renderAdminResourcesUI = renderAdminResourcesUI;
            window.handleAddSubject = handleAddSubject;
            window.downloadAdminSubjectExcel = downloadAdminSubjectExcel;
            window.importAdminSubjectExcel = importAdminSubjectExcel;
            window.removeAdminSubject = removeAdminSubject;
            window.handleAdminAddClass = handleAdminAddClass;
            window.handleAddVenue = handleAddVenue;
            window.downloadAdminVenueExcel = downloadAdminVenueExcel;
            window.importAdminVenueExcel = importAdminVenueExcel;
            window.removeAdminVenue = removeAdminVenue;
            window.populateEditSubjectSelect = populateEditSubjectSelect;
            window.populateEditVenueSelect = populateEditVenueSelect;
            window.currentNotifKey = currentNotifKey;
            window.loadNotificationRecord = loadNotificationRecord;
            window.saveNotificationRecord = saveNotificationRecord;
            window.openNotificationModal = openNotificationModal;
            window.handleNotificationRegister = handleNotificationRegister;
            window.renderNotificationStatus = renderNotificationStatus;
            window.handleForgotPasswordSubmit = handleForgotPasswordSubmit;
            window.safetyNormalizePhone = safetyNormalizePhone;
            window.downloadTimetablePNG = downloadTimetablePNG;
            window.exportTimetableCSV = exportTimetableCSV;
            window.loadPeriodNotifications = loadPeriodNotifications;
            window.savePeriodNotifications = savePeriodNotifications;
            window.getDateForDayName = getDateForDayName;
            window.purgeExpiredPeriodNotifications = purgeExpiredPeriodNotifications;
            window.renderPeriodNotifications = renderPeriodNotifications;
            window.createFacultyChangeNotification = createFacultyChangeNotification;
            window.showToast = showToast;

            window.updateBannerHeaders = function (targetSec) {
                let metaBatch = null;
                let metaSemStr = null;
                let metaAyStr = null;

                if (targetSec) {
                    try {
                        const ttStr = localStorage.getItem('sece_tt_built_' + targetSec);
                        if (ttStr) {
                            const ttData = JSON.parse(ttStr);
                            if (ttData && ttData.metadata) {
                                const b = parseInt(ttData.metadata.batch);
                                if (!isNaN(b)) {
                                    metaBatch = `${b} - ${b + 4}`;

                                    const y = parseInt(ttData.metadata.year);
                                    const s = parseInt(ttData.metadata.semester);

                                    if (!isNaN(y) && !isNaN(s)) {
                                        const roman = ["", "I", "II", "III", "IV", "V", "VI", "VII", "VIII"];
                                        metaSemStr = `${roman[y] || y} Year / ${roman[s] || s} Semester`;

                                        const ayStart = b + y - 1;
                                        metaAyStr = `${ayStart} - ${ayStart + 1}`;
                                    }
                                }
                            }
                        }
                    } catch (e) {
                        console.error("Error reading timetable metadata", e);
                    }
                }

                const batchTextHeader = document.getElementById('batchTextHeader');
                const batchTextHeaderStudents = document.getElementById('batchTextHeaderStudents');
                const semTextHeader = document.getElementById('semTextHeader');
                const semTextHeaderStudents = document.getElementById('semTextHeaderStudents');
                const ayTextHeader = document.getElementById('ayTextHeader');
                const ayTextHeaderStudents = document.getElementById('ayTextHeaderStudents');

                function setHeader(el, metaValue, globalKey, defaultVal) {
                    if (!el) return;
                    el.contentEditable = false;
                    if (metaValue) {
                        if (el.tagName === 'INPUT') el.value = metaValue;
                        else el.innerText = metaValue;
                    } else {
                        const customVal = localStorage.getItem(globalKey);
                        if (customVal) {
                            if (el.tagName === 'INPUT') el.value = customVal;
                            else el.innerText = customVal;
                        } else if (defaultVal) {
                            if (el.tagName === 'INPUT') el.value = defaultVal;
                            else el.innerText = defaultVal;
                        }
                    }
                }

                setHeader(batchTextHeader, metaBatch, 'sece_global_custom_batch', '2024 - 2028');
                setHeader(batchTextHeaderStudents, metaBatch, 'sece_global_custom_batch', '2024 - 2028');
                setHeader(semTextHeader, metaSemStr, 'sece_global_custom_sem', 'II Year / III Semester');
                setHeader(semTextHeaderStudents, metaSemStr, 'sece_global_custom_sem', 'II Year / III Semester');
                setHeader(ayTextHeader, metaAyStr, 'sece_global_custom_ay', '2026 - 2027');
                setHeader(ayTextHeaderStudents, metaAyStr, 'sece_global_custom_ay', '2026 - 2027');
            };

            window.saveBatchSemEdit = function () {
                const batchInput = document.getElementById('modalBatchInputStandalone') || document.getElementById('modalBatchInput');
                const yearSelect = document.getElementById('modalYearSelectStandalone') || document.getElementById('modalYearSelect');
                const semSelect = document.getElementById('modalSemSelectStandalone') || document.getElementById('modalSemSelect');
                const ayInput = document.getElementById('modalAcademicYearStandalone') || document.getElementById('modalAcademicYear');

                const batchStart = batchInput ? parseInt(batchInput.value) || 2024 : 2024;
                const year = yearSelect ? yearSelect.value : "III Year";
                const sem = semSelect ? semSelect.value : "III Semester";

                // Allow overriding academic year if they typed something manually
                let ay = ayInput ? ayInput.value.trim() : "";
                if (!ay) {
                    const ayStart = batchStart + 2;
                    ay = `${ayStart} - ${ayStart + 1}`;
                }

                const batchText = `${batchStart} - ${batchStart + 4}`;
                const semText = sem; // E.g. "III Semester"

                const batchSpan = document.getElementById('batchTextHeader');
                if (batchSpan) batchSpan.innerText = batchText;
                const batchSpanStudents = document.getElementById('batchTextHeaderStudents');
                if (batchSpanStudents) batchSpanStudents.innerText = batchText;

                const semSpan = document.getElementById('semTextHeader');
                if (semSpan) semSpan.innerText = semText;
                const semSpanStudents = document.getElementById('semTextHeaderStudents');
                if (semSpanStudents) semSpanStudents.innerText = semText;

                const aySpan = document.getElementById('ayTextHeader');
                if (aySpan) {
                    if (aySpan.tagName === 'INPUT') aySpan.value = ay;
                    else aySpan.innerText = ay;
                }
                const aySpanStudents = document.getElementById('ayTextHeaderStudents');
                if (aySpanStudents) aySpanStudents.innerText = ay;

                localStorage.setItem('sece_global_custom_batch', batchText);
                localStorage.setItem('sece_global_custom_sem', semText);
                localStorage.setItem('sece_global_custom_ay', ay);

                showToast('Success', 'Global timetable details updated.');
            };

            // Fix for Bootstrap modal aria-hidden focus warning
            document.addEventListener('hide.bs.modal', function (event) {
                if (document.activeElement) {
                    document.activeElement.blur();
                }
            });

            window.onRosterFilterChange = function () {
                renderEnrolledStudentsRoster();
            };

            function renderEnrolledStudentsRoster() {
                const tbody = document.getElementById('enrolledStudentsRosterBody');
                if (!tbody) return;

                const filterDept = document.getElementById('rosterFilterDept')?.value || '';
                const filterYear = document.getElementById('rosterFilterYear')?.value || '';
                const filterSection = document.getElementById('rosterFilterSection')?.value || '';

                let visibleStudents = typeof studentsRoster !== 'undefined' ? studentsRoster : [];

                if (filterDept) {
                    visibleStudents = visibleStudents.filter(s => {
                        const dept = s.department ? (s.department.code || s.department.name) : (s.dept || '');
                        return dept.toLowerCase() === filterDept.toLowerCase();
                    });
                }

                if (filterYear) {
                    visibleStudents = visibleStudents.filter(s => {
                        const sem = String(s.semester || s.sem || '');
                        if (filterYear === 'I') return sem === '1' || sem === '2';
                        if (filterYear === 'II') return sem === '3' || sem === '4';
                        if (filterYear === 'III') return sem === '5' || sem === '6';
                        if (filterYear === 'IV') return sem === '7' || sem === '8';
                        return true;
                    });
                }

                if (filterSection) {
                    visibleStudents = visibleStudents.filter(s => {
                        const sn = (s.section && (s.section.sectionName || s.section.name)) || s.sec || '';
                        return sn.toLowerCase() === filterSection.toLowerCase();
                    });
                }

                const countEl = document.getElementById('rosterCount');
                if (countEl) countEl.innerText = visibleStudents.length;

                tbody.innerHTML = '';

                if (visibleStudents.length === 0) {
                    tbody.innerHTML = '<tr><td colspan="7" class="text-center text-muted py-3">No students found matching the selected filters.</td></tr>';
                    return;
                }

                visibleStudents.forEach((s, idx) => {
                    const tr = document.createElement('tr');
                    const roll = s.registerNumber || s.roll || '-';
                    const stuRollNo = s.rollNumber || '-';
                    const name = _getStudentDisplayName(s);
                    const sec = s.section ? (s.section.sectionName || s.section.name) : (s.sec || '-');
                    const email = s.collegeEmail || s.email || '-';
                    const phone = s.phone || '-';

                    // Pass the correct ID for edit/deletion
                    const actionArg = s.id ? s.id : `'${roll}'`;

                    tr.innerHTML = `
            <td><strong class="text-info">${escapeHtml(roll)}</strong></td>
            <td>${escapeHtml(stuRollNo)}</td>
            <td>${escapeHtml(name)}</td>
            <td><span class="badge bg-secondary">${escapeHtml(sec)}</span></td>
            <td><small>${escapeHtml(email)}</small></td>
            <td>${escapeHtml(phone)}</td>
            <td class="text-center text-nowrap">
                <button class="btn btn-sm btn-outline-warning py-0 me-1" onclick="window.editPersistentStudent(${actionArg})" title="Edit student"><i class="fa-solid fa-pen"></i></button>
                <button class="btn btn-sm btn-outline-danger py-0" onclick="window.deletePersistentStudent(${actionArg})" title="Delete student"><i class="fa-solid fa-trash"></i></button>
            </td>
        `;
                    tbody.appendChild(tr);
                });
            }
            window.renderEnrolledStudentsRoster = renderEnrolledStudentsRoster;

            // Helper: get the localStorage key for the logged-in faculty's personal TT
            function _getFacultyTTKey() {
                const uname = String(localStorage.getItem('sece_logged_in_user') || 'faculty').toLowerCase();
                return 'faculty_personal_tt_' + uname;
            }

            /* replaced */

            // Render the saved faculty personal TT as a read-only panel in the faculty dashboard
            /* replaced */

            window.searchUserCredentials = async function () {
                const input = document.getElementById('credentialSearchInput');
                const query = input ? input.value.trim().toLowerCase() : '';

                const fetchFn = (typeof apiFetch === 'function') ? apiFetch : fetch;

                // Students
                const studentsTbody = document.getElementById('credStudentsList');
                if (studentsTbody) {
                    studentsTbody.innerHTML = '<tr><td colSpan="4" class="text-center text-muted py-4">Loading students...</td></tr>';
                    let students = [];
                    try {
                        const res = await fetchFn('/api/students');
                        if (res.ok) students = await res.json();
                    } catch (e) { console.warn("Failed to load students for credentials view", e); }

                    const filtered = query ? students.filter(s =>
                        (s.roll && String(s.roll).toLowerCase().includes(query)) ||
                        (s.registerNumber && String(s.registerNumber).toLowerCase().includes(query)) ||
                        (getStudentFullName(s).toLowerCase().includes(query))
                    ) : students;

                    if (filtered.length === 0) {
                        studentsTbody.innerHTML = '<tr><td colSpan="4" class="text-center text-muted py-4">No students found.</td></tr>';
                    } else {
                        studentsTbody.innerHTML = filtered.map(s => {
                            const fullName = getStudentFullName(s);
                            const roll = s.registerNumber || s.roll;
                            let username = roll ? String(roll).toLowerCase() : '-';
                            if (s.user && s.user.username) username = s.user.username;
                            let password = 'student123';
                            if (s.user && s.user.rawPassword) {
                                password = s.user.rawPassword;
                            } else if (s.phone && String(s.phone).length >= 4 && s.firstName) {
                                const phone = String(s.phone).replace(/\D/g, '');
                                const last4 = phone.length >= 4 ? phone.slice(-4) : '0000';
                                password = s.firstName.split(' ')[0].toUpperCase() + last4;
                            }
                            const secDisplay = s.section ? (s.section.sectionName || s.section.name || s.section.id || s.section) : (s.sec || '-');
                            return `<tr>
                    <td><code class="text-warning">${username}</code></td>
                    <td>${fullName}</td>
                    <td><span class="badge bg-secondary">${secDisplay}</span></td>
                    <td><code class="text-info">${password}</code></td>
                </tr>`;
                        }).join('');
                    }
                }

                // Faculty
                const facultyTbody = document.getElementById('credFacultyList');
                if (facultyTbody) {
                    facultyTbody.innerHTML = '<tr><td colSpan="4" class="text-center text-muted py-4">Loading faculty...</td></tr>';
                    let facultyList = [];
                    try {
                        const res = await fetchFn('/api/teachers');
                        if (res.ok) facultyList = await res.json();
                    } catch (e) { console.warn("Failed to load faculty for credentials view", e); }

                    const filtered = query ? facultyList.filter(f =>
                        (getFacultyFullName(f).toLowerCase().includes(query)) ||
                        (f.department && f.department.code && String(f.department.code).toLowerCase().includes(query))
                    ) : facultyList;

                    if (filtered.length === 0) {
                        facultyTbody.innerHTML = '<tr><td colSpan="4" class="text-center text-muted py-4">No faculty found.</td></tr>';
                    } else {
                        facultyTbody.innerHTML = filtered.map(f => {
                            const fullName = getFacultyFullName(f);
                            let username = f.username || '-';
                            if (f.user && f.user.username) username = f.user.username;
                            let password = 'faculty123';
                            if (f.user && f.user.rawPassword) password = f.user.rawPassword;
                            const deptDisplay = f.department ? (f.department.code || f.department.name) : '-';
                            return `<tr>
                    <td>${fullName}</td>
                    <td><span class="badge bg-primary">${deptDisplay}</span></td>
                    <td><code class="text-warning">${username}</code></td>
                    <td><code class="text-info">${password}</code></td>
                </tr>`;
                        }).join('');
                    }
                }

                // Advisor
                const advisorTbody = document.getElementById('credAdvisorList');
                if (advisorTbody) {
                    let advisors = (window.staffDirectory || []).filter(s => s.classAdvisorFor);
                    if (query) {
                        advisors = advisors.filter(a =>
                            (a.displayName || a.name || '').toLowerCase().includes(query) ||
                            (a.classAdvisorFor || '').toLowerCase().includes(query)
                        );
                    }

                    if (advisors.length === 0) {
                        advisorTbody.innerHTML = '<tr><td colSpan="4" class="text-center text-muted py-4">No Class Advisors found.</td></tr>';
                    } else {
                        advisorTbody.innerHTML = advisors.map(a => {
                            const username = buildClassAdvisorUsername(a.name);
                            const password = getClassAdvisorPassword(username);
                            return `<tr>
                    <td>${a.displayName || a.name}</td>
                    <td><span class="badge bg-success">${a.classAdvisorFor}</span></td>
                    <td><code class="text-warning">${username}</code></td>
                    <td><code class="text-info">${password}</code></td>
                </tr>`;
                        }).join('');
                    }
                }
            };

            window.searchAdminFacultyDetails = async function () {
                const tbody = document.getElementById('adminFacultyDetailsBody');
                const searchInput = document.getElementById('adminFacultySearchInput');
                if (!tbody) return;

                tbody.innerHTML = '<tr><td colSpan="8" class="text-center text-muted py-4">Loading faculty details...</td></tr>';

                let facultyList = window.lastLoadedFaculty;
                if (!facultyList || facultyList.length === 0) {
                    try {
                        const res = await apiFetch('/api/teachers');
                        if (res.ok) {
                            facultyList = await res.json();
                            window.lastLoadedFaculty = facultyList;
                        } else {
                            facultyList = window.staffDirectory || [];
                        }
                    } catch (e) {
                        facultyList = window.staffDirectory || [];
                    }
                }

                const query = searchInput ? searchInput.value.toLowerCase().trim() : '';

                const filtered = query ? facultyList.filter(f =>
                    (f.employeeId && f.employeeId.toLowerCase().includes(query)) ||
                    (f.designation && f.designation.toLowerCase().includes(query)) ||
                    (f.firstName && f.firstName.toLowerCase().includes(query)) ||
                    (f.lastName && f.lastName.toLowerCase().includes(query)) ||
                    (f.name && f.name.toLowerCase().includes(query)) ||
                    (f.department && (f.department.name || f.department).toLowerCase().includes(query))
                ) : facultyList;

                if (!filtered || filtered.length === 0) {
                    tbody.innerHTML = '<tr><td colSpan="5" class="text-center text-muted py-4">No faculty found.</td></tr>';
                    return;
                }

                tbody.innerHTML = filtered.map(f => {
                    const name = _getFacultyDisplayName(f);
                    const designation = String(f.designation || '').trim();
                    const dept = f.department ? (f.department.name || f.department) : (f.dept || '-');

                    return `
        <tr>
            <td class="align-middle">
                <div class="d-flex flex-column align-items-center">
                    <strong class="text-info">${escapeHtml(name)}</strong>
                    ${designation ? `<small class="text-warning mt-1">${escapeHtml(designation)}</small>` : ''}
                    <small class="badge bg-secondary mt-1">${escapeHtml(f.employeeId || '')}</small>
                </div>
            </td>
            <td class="align-middle">
                <div class="d-flex flex-column">
                    <span class="fw-bold text-warning"><i class="fa-solid fa-building-columns me-1" style="font-size:0.75rem;"></i>${escapeHtml(dept)}</span>
                    <small class="text-info mt-1"><i class="fa-solid fa-book me-1" style="font-size:0.75rem;"></i>${escapeHtml(f.subjectHandling || 'N/A')}</small>
                </div>
            </td>
            <td class="align-middle">
                <div class="d-flex flex-column gap-1">
                    <small title="College Email"><i class="fa-solid fa-envelope text-primary me-1"></i>${escapeHtml(f.collegeEmail || '-')}</small>
                </div>
            </td>
            <td class="align-middle">
                <div class="d-flex flex-column gap-1">
                    <small title="Primary Mobile"><i class="fa-solid fa-phone text-success me-1"></i>${f.phone1 || f.phone || '-'}</small>
                    ${f.phone2 || f.altPhone ? `<small class="text-muted" title="Secondary Mobile"><i class="fa-solid fa-mobile-screen me-1"></i>${f.phone2 || f.altPhone}</small>` : ''}
                </div>
            </td>
            <td class="align-middle">
                <div class="d-flex gap-2 justify-content-center">
                    <button class="btn btn-sm btn-outline-warning py-1 px-2" onclick="window.editPersistentFaculty(${f.id || `'${f.name}'`})" title="Edit"><i class="fa-solid fa-pen-to-square"></i></button>
                    <button class="btn btn-sm btn-outline-danger py-1 px-2" onclick="window.deletePersistentFaculty(${f.id || `'${f.name}'`})" title="Delete"><i class="fa-solid fa-trash-can"></i></button>
                </div>
            </td>
        </tr>
    `}).join('');
            };

            // Updates the scrolling announcement ticker bar at the top of the page
            function updateAnnouncementTicker() {
                const container = document.getElementById('announcementTickerContainer');
                const marquee = document.getElementById('announcementMarquee');
                if (!container || !marquee) return;

                let announcements = JSON.parse(localStorage.getItem('sece_announcements') || '[]');
                let badgeCount = 0;

                if (typeof loadPeriodNotifications === 'function') {
                    const role = typeof getEffectiveRole === 'function' ? getEffectiveRole() : '';
                    const today = typeof todayDateStr === 'function' ? todayDateStr() : new Date().toISOString().split('T')[0];
                    const allNotifs = loadPeriodNotifications().filter(n => n.date === today);
                    const tickerPeriodKey = n =>
                        `${n.date}__${n.section || ''}__${n.day || getTodayDayName()}__${Number(n.period) - 1}`;
                    const leavePeriodKeys = new Set(
                        allNotifs.filter(n => n.source === 'leave').map(tickerPeriodKey)
                    );
                    const tickerNotificationText = n => {
                        const periodKey = tickerPeriodKey(n);
                        const coverage = coverageRequests[periodKey];
                        const substitution = substitutions[periodKey];
                        const substituteFaculty = substitution?.substituteFaculty
                            || (coverage?.status === 'ACCEPTED' ? coverage.requestedBy : '')
                            || (n.staff && n.staff.trim().toLowerCase() !== 'coverage pending' ? n.staff : '');
                        const periodLabel = `Period ${n.period} (${n.section})`;

                        if (n.source === 'leave') {
                            const facultyStatus = n.originalFaculty ? `Faculty ${n.originalFaculty} is on leave. ` : '';
                            if (substituteFaculty) return `${facultyStatus}${periodLabel} is covered by ${substituteFaculty}.`;
                            if (coverage?.status === 'REQUESTED' && coverage.requestedBy) {
                                return `${facultyStatus}${periodLabel} coverage requested by ${coverage.requestedBy}.`;
                            }
                            return `${facultyStatus}${periodLabel} is open for coverage.`;
                        }
                        if (n.source === 'substitution') {
                            return `${periodLabel} is covered by ${substituteFaculty || n.staff}.`;
                        }
                        if (n.source === 'auto') {
                            return `${periodLabel} assignment updated to ${n.staff}.`;
                        }
                        return `${periodLabel} handled by ${n.staff}.`;
                    };

                    if (role === 'STUDENT') {
                        let studentSec = window.currentSection;
                        if (typeof currentStudentRecord === 'function') {
                            const rec = currentStudentRecord();
                            if (rec && rec.sec) studentSec = rec.sec;
                        }

                        // For the badge: match the modal logic which shows all relevant notifications
                        const classNotifs = allNotifs.filter(n => !n.section || n.section === studentSec || n.section === 'All');
                        badgeCount = classNotifs.length;

                        // For the marquee: only show specific class substitutions
                        const exactClassNotifs = allNotifs.filter(n =>
                            n.section === window.currentSection
                            && !(n.source === 'substitution' && leavePeriodKeys.has(tickerPeriodKey(n)))
                        );
                        exactClassNotifs.forEach(n => {
                            announcements.push({ text: tickerNotificationText(n) });
                        });
                    } else if (role === 'ADMIN' || role === 'FACULTY') {
                        allNotifs.filter(n =>
                            n.source !== 'admin_faculty_tt_change'
                            && !(n.source === 'substitution' && leavePeriodKeys.has(tickerPeriodKey(n)))
                        ).forEach(n => {
                            announcements.push({ text: tickerNotificationText(n) });
                        });

                        // Count only leave records and coverage requests in the leave notification badge.
                        const todaysLeaves = {};
                        if (typeof coverageRequests !== 'undefined') {
                            Object.values(coverageRequests).forEach(req => {
                                if (req.date === today && req.absentStaff) todaysLeaves[req.absentStaff] = true;
                            });
                        }
                        allNotifs.filter(n => n.source === 'leave').forEach(n => {
                            let fac = n.originalFaculty;
                            if (!fac || fac.trim() === '') {
                                const pIdx = parseInt(n.period) - 1;
                                const sec = n.section || (typeof currentSection !== 'undefined' ? currentSection : 'II CSE C');
                                let dayName = n.day;
                                if (!dayName) {
                                    const daysArr = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                                    const dObj = new Date(n.date);
                                    if (!isNaN(dObj.getTime())) dayName = daysArr[dObj.getDay()];
                                }

                                if (sec && dayName && timetableData[sec] && timetableData[sec][dayName] && timetableData[sec][dayName][pIdx]) {
                                    fac = timetableData[sec][dayName][pIdx].faculty;
                                }
                                if (!fac || fac.trim() === '' || fac === '-') {
                                    fac = 'Unknown/Vacant Faculty';
                                }
                            }
                            todaysLeaves[fac] = true;
                        });
                        const adminFacCount = (role === 'FACULTY' && typeof getFacultyAdminTtNotifications === 'function')
                            ? getFacultyAdminTtNotifications().length
                            : 0;
                        badgeCount = Object.keys(todaysLeaves).length + adminFacCount;
                    }
                }

                // Update the notification badge on the bell icon only when changed
                const badge = document.getElementById('headerNotifBadge');
                if (badge && window._lastBadgeCount !== badgeCount) {
                    window._lastBadgeCount = badgeCount;
                    if (badgeCount > 0) {
                        badge.innerText = badgeCount;
                        badge.style.display = 'block';
                    } else {
                        badge.style.display = 'none';
                    }
                }

                if (announcements.length === 0) {
                    if (window._lastTickerVisible !== false) {
                        window._lastTickerVisible = false;
                        window._lastTickerHtml = '';
                        container.style.display = 'none';
                    }
                    return;
                }

                // Build scrolling ticker text
                const tickerHtml = announcements.map(a =>
                    `<i class="fa-solid fa-star text-warning me-2" style="font-size:0.8rem"></i><span class="me-5 fw-bold">${a.text}</span>`
                ).join('<span class="mx-3 text-warning opacity-75">&#9733;</span>');

                if (window._lastTickerHtml !== tickerHtml) {
                    window._lastTickerHtml = tickerHtml;
                    marquee.innerHTML = tickerHtml;
                }
                if (window._lastTickerVisible !== true) {
                    window._lastTickerVisible = true;
                    container.style.display = 'block';
                }
            }
            window.updateAnnouncementTicker = updateAnnouncementTicker;

            // Sync ticker with localStorage without restarting marquee animation unnecessarily
            if (window.__announcementTickerInterval) clearInterval(window.__announcementTickerInterval);
            window.__announcementTickerInterval = setInterval(updateAnnouncementTicker, 3000);


            window.renderAnnouncements = function () {
                const tbody = document.getElementById('manageAnnouncementsBody');
                const announcements = JSON.parse(localStorage.getItem('sece_announcements') || '[]');

                if (tbody) {
                    if (announcements.length === 0) {
                        tbody.innerHTML = '<tr><td colSpan="2" class="text-center text-muted py-4">No announcements yet. Use the field above to post one.</td></tr>';
                    } else {
                        tbody.innerHTML = announcements.map((a, idx) => `
                <tr>
                    <td class="text-start">${a.text} <br><small class="text-muted">${a.date}</small></td>
                    <td class="text-center"><button class="btn btn-sm btn-outline-danger" onclick="window.deleteAnnouncement(${idx})"><i class="fa-solid fa-trash"></i></button></td>
                </tr>
            `).join('');
                    }
                }

                // Always update the ticker bar too
                updateAnnouncementTicker();
            };

            window.renderManageAnnouncementsList = window.renderAnnouncements;

            window.addAnnouncement = function () {
                const input = document.getElementById('newAnnouncementInput');
                if (!input || !input.value.trim()) { alert('Please enter an announcement text.'); return; }
                const announcements = JSON.parse(localStorage.getItem('sece_announcements') || '[]');
                announcements.unshift({ text: input.value.trim(), date: new Date().toLocaleString() });
                localStorage.setItem('sece_announcements', JSON.stringify(announcements));
                input.value = '';
                window.renderAnnouncements();
            };

            window.deleteAnnouncement = function (idx) {
                if (!confirm('Delete this announcement?')) return;
                const announcements = JSON.parse(localStorage.getItem('sece_announcements') || '[]');
                announcements.splice(idx, 1);
                localStorage.setItem('sece_announcements', JSON.stringify(announcements));
                window.renderAnnouncements();
            };

            window.renderAssignTaskList = async function () {
                const secSel = document.getElementById('newTaskSectionInput');
                if (secSel && secSel.options.length <= 1) {
                    secSel.innerHTML = '<option value="">Loading sections...</option>';
                    try {
                        const token = localStorage.getItem('jwt_token') || '';
                        const headers = token ? { 'Authorization': 'Bearer ' + token } : {};
                        const secRes = await fetch('/api/sections', { headers });
                        if (secRes.ok) {
                            const sections = await secRes.json();
                            secSel.innerHTML = '<option value="">-- Select Section --</option>' +
                                sections.map(s => {
                                    const label = s.sectionName || ('Section ' + s.id);
                                    return `<option value="${s.id}" data-name="${label}">${label}</option>`;
                                }).join('');
                        } else {
                            secSel.innerHTML = '<option value="">Error loading sections</option>';
                        }
                    } catch (e) {
                        secSel.innerHTML = '<option value="">Error loading sections</option>';
                    }
                }

                const tbody = document.getElementById('assignTasksBody');
                const tasks = JSON.parse(localStorage.getItem('sece_class_tasks') || '[]');
                if (tbody) {
                    if (tasks.length === 0) {
                        tbody.innerHTML = '<tr><td colSpan="3" class="text-center text-muted py-4">No tasks assigned yet.</td></tr>';
                    } else {
                        tbody.innerHTML = tasks.map((t, idx) => `
                <tr>
                    <td class="text-center fw-bold text-info">${t.sectionName}</td>
                    <td class="text-start">${t.text} <br><small class="text-muted">${t.date}</small></td>
                    <td class="text-center">
                        <button class="btn btn-sm btn-outline-warning me-2" onclick="window.editAssignTask(${idx})"><i class="fa-solid fa-pen"></i></button>
                        <button class="btn btn-sm btn-outline-danger" onclick="window.deleteAssignTask(${idx})"><i class="fa-solid fa-trash"></i></button>
                    </td>
                </tr>
            `).join('');
                    }
                }
            };

            window.addAssignTask = function () {
                const input = document.getElementById('newTaskInput');
                const secSel = document.getElementById('newTaskSectionInput');

                if (!secSel || !secSel.value) {
                    alert('Please select a section.');
                    return;
                }
                if (!input || !input.value.trim()) {
                    alert('Please enter a task message.');
                    return;
                }

                const sectionName = secSel.options[secSel.selectedIndex].getAttribute('data-name') || secSel.options[secSel.selectedIndex].text;

                const tasks = JSON.parse(localStorage.getItem('sece_class_tasks') || '[]');
                tasks.unshift({
                    sectionId: secSel.value,
                    sectionName: sectionName,
                    text: input.value.trim(),
                    date: new Date().toLocaleString()
                });

                localStorage.setItem('sece_class_tasks', JSON.stringify(tasks));
                input.value = '';
                window.renderAssignTaskList();
            };

            window.deleteAssignTask = function (idx) {
                if (!confirm('Delete this task?')) return;
                const tasks = JSON.parse(localStorage.getItem('sece_class_tasks') || '[]');
                tasks.splice(idx, 1);
                localStorage.setItem('sece_class_tasks', JSON.stringify(tasks));
                window.renderAssignTaskList();
            };

            window.editAssignTask = function (idx) {
                const tasks = JSON.parse(localStorage.getItem('sece_class_tasks') || '[]');
                const t = tasks[idx];
                if (!t) return;

                const newText = prompt('Edit Task Message:', t.text);
                if (newText !== null && newText.trim() !== '') {
                    t.text = newText.trim();
                    t.date = new Date().toLocaleString() + ' (Edited)';
                    localStorage.setItem('sece_class_tasks', JSON.stringify(tasks));
                    window.renderAssignTaskList();
                }
            };

            window.renderStudentTasks = async function () {
                const listDiv = document.getElementById('studentTasksList');
                if (!listDiv) return;

                listDiv.innerHTML = '<div class="text-center text-muted py-4"><span class="spinner-border spinner-border-sm me-2"></span>Loading tasks...</div>';

                // Get student section
                const username = localStorage.getItem('sece_logged_in_user');
                if (!username) {
                    listDiv.innerHTML = '<div class="alert alert-danger">Error: Not logged in.</div>';
                    return;
                }

                let sectionId = null;
                try {
                    const token = localStorage.getItem('jwt_token') || '';
                    const headers = token ? { 'Authorization': 'Bearer ' + token } : {};
                    const res = await fetch('/api/students', { headers });
                    if (res.ok) {
                        const students = await res.json();
                        const me = students.find(s =>
                            (s.user && s.user.username === username) ||
                            s.username === username ||
                            String(s.registerNumber || '').toLowerCase() === username
                        );
                        if (me && me.section) sectionId = me.section.id;
                    }
                } catch (e) {
                    console.error(e);
                }

                if (!sectionId) {
                    listDiv.innerHTML = '<div class="alert alert-warning">Could not determine your class section. Make sure you are assigned to a section.</div>';
                    return;
                }

                // Fetch tasks from local storage
                const tasks = JSON.parse(localStorage.getItem('sece_class_tasks') || '[]');
                const myTasks = tasks.filter(t => parseInt(t.sectionId) === sectionId);

                if (myTasks.length === 0) {
                    listDiv.innerHTML = '<div class="text-center text-muted py-4"><i class="fa-solid fa-mug-hot text-secondary mb-2" style="font-size:2rem;"></i><br/>No active tasks for your class right now!</div>';
                    return;
                }

                listDiv.innerHTML = myTasks.map(t => `
        <div class="card bg-dark border-warning shadow-sm">
            <div class="card-body">
                <div class="d-flex justify-content-between align-items-center mb-2">
                    <h6 class="text-warning fw-bold mb-0"><i class="fa-solid fa-thumbtack me-2"></i>Task Assigned</h6>
                    <small class="text-muted">${t.date}</small>
                </div>
                <p class="card-text text-white mb-0" style="white-space:pre-wrap;">${t.text}</p>
            </div>
        </div>
    `).join('');
            };

            window.shareViaWhatsApp = function () {
                const link = document.getElementById('shareAppLinkInput')?.value || window.location.href;
                window.open('https://api.whatsapp.com/send?text=' + encodeURIComponent('Check out the SECE Timetable App: ' + link), '_blank');
            };

            window.shareViaMessage = function () {
                const link = document.getElementById('shareAppLinkInput')?.value || window.location.href;
                window.open('sms:?body=' + encodeURIComponent('Check out the SECE Timetable App: ' + link), '_blank');
            };

            window.shareViaWebAPI = function () {
                const link = document.getElementById('shareAppLinkInput')?.value || window.location.href;
                if (navigator.share) {
                    navigator.share({
                        title: 'SECE Timetable App',
                        text: 'Check out the SECE Timetable App',
                        url: link
                    }).catch(console.error);
                } else {
                    alert('Web Share API not supported on this browser. Link copied to clipboard.');
                    navigator.clipboard.writeText(link);
                }
            };

            function _initModalListeners() {
                setTimeout(() => { if (typeof updateAnnouncementTicker === 'function') updateAnnouncementTicker(); }, 300);

                let attempts = 0;
                const bindModals = () => {
                    attempts++;
                    const credModalEl = document.getElementById('viewCredentialsModal');
                    if (credModalEl && !credModalEl.dataset.initialized) {
                        credModalEl.dataset.initialized = 'true';
                        credModalEl.addEventListener('show.bs.modal', () => { if (window.renderCredentialsList) window.renderCredentialsList(); });
                    }

                    const adminFacModalEl = document.getElementById('adminFacultyDetailsModal');
                    if (adminFacModalEl && !adminFacModalEl.dataset.initialized) {
                        adminFacModalEl.dataset.initialized = 'true';
                        adminFacModalEl.addEventListener('show.bs.modal', () => { if (window.renderAdminFacultyDetails) window.renderAdminFacultyDetails(); });
                    }

                    const annModalEl = document.getElementById('manageAnnouncementsModal');
                    if (annModalEl && !annModalEl.dataset.initialized) {
                        annModalEl.dataset.initialized = 'true';
                        annModalEl.addEventListener('show.bs.modal', () => { if (window.renderAnnouncements) window.renderAnnouncements(); });
                    }

                    const shareModalEl = document.getElementById('shareAppModal');
                    if (shareModalEl && !shareModalEl.dataset.initialized) {
                        shareModalEl.dataset.initialized = 'true';
                        shareModalEl.addEventListener('show.bs.modal', () => {
                            const input = document.getElementById('shareAppLinkInput');
                            if (input) input.value = window.location.origin;
                        });
                    }
                    const avtModalEl = document.getElementById('adminViewEditTimetableModal');
                    if (avtModalEl && !avtModalEl.dataset.initialized) {
                        avtModalEl.dataset.initialized = 'true';
                        avtModalEl.addEventListener('show.bs.modal', () => { if (window.initAdminViewEditTimetableModal) window.initAdminViewEditTimetableModal(); });
                    }

                    const adminFacTtModalEl = document.getElementById('adminFacultyTimetableModal');
                    if (adminFacTtModalEl && !adminFacTtModalEl.dataset.initialized) {
                        adminFacTtModalEl.dataset.initialized = 'true';
                        adminFacTtModalEl.addEventListener('show.bs.modal', () => {
                            if (window.refreshTtSuggestionCatalog) window.refreshTtSuggestionCatalog(true);
                            if (window.openAdminFacultyTimetableModal) window.openAdminFacultyTimetableModal();
                        });
                    }

                    const uploadAssignModalEl = document.getElementById('adminUploadAssignTtModal');
                    if (uploadAssignModalEl && !uploadAssignModalEl.dataset.initialized) {
                        uploadAssignModalEl.dataset.initialized = 'true';
                        uploadAssignModalEl.addEventListener('show.bs.modal', () => {
                            if (window.refreshTtSuggestionCatalog) window.refreshTtSuggestionCatalog(true);
                            if (window.openUploadAssignTtModal) window.openUploadAssignTtModal();
                        });
                    }

                    const ttBuilderModalEl = document.getElementById('timetableBuilderModal');
                    if (ttBuilderModalEl && !ttBuilderModalEl.dataset.initialized) {
                        ttBuilderModalEl.dataset.initialized = 'true';
                        ttBuilderModalEl.addEventListener('show.bs.modal', () => {
                            if (window.refreshTtSuggestionCatalog) window.refreshTtSuggestionCatalog(true);
                        });
                    }

                    const myTtModalEl = document.getElementById('myTimetableModal');
                    if (myTtModalEl && !myTtModalEl.dataset.initialized) {
                        myTtModalEl.dataset.initialized = 'true';
                        myTtModalEl.addEventListener('show.bs.modal', () => {
                            if (window.refreshTtSuggestionCatalog) window.refreshTtSuggestionCatalog(true);
                        });
                    }

                    const editPeriodModalEl = document.getElementById('editPeriodModal');
                    if (editPeriodModalEl && !editPeriodModalEl.dataset.initialized) {
                        editPeriodModalEl.dataset.initialized = 'true';
                        editPeriodModalEl.addEventListener('show.bs.modal', () => {
                            if (window.refreshTtSuggestionCatalog) window.refreshTtSuggestionCatalog(true);
                        });
                    }

                    const viewStuTtModalEl = document.getElementById('adminViewStudentTtModal');
                    if (viewStuTtModalEl && !viewStuTtModalEl.dataset.initialized) {
                        viewStuTtModalEl.dataset.initialized = 'true';
                        viewStuTtModalEl.addEventListener('show.bs.modal', () => { if (window.openAdminViewStudentTtModal) window.openAdminViewStudentTtModal(); });
                    }

                    const ticker = document.getElementById('announcementTickerContainer');
                    if (ticker && !ticker.dataset.initialized) {
                        ticker.dataset.initialized = 'true';
                        if (typeof updateAnnouncementTicker === 'function') updateAnnouncementTicker();
                    }

                    const allDone = credModalEl && adminFacModalEl && annModalEl && shareModalEl && avtModalEl && adminFacTtModalEl && uploadAssignModalEl && viewStuTtModalEl && ticker;
                    if ((allDone || attempts >= 15) && window.__modalInitInterval) {
                        clearInterval(window.__modalInitInterval);
                        window.__modalInitInterval = null;
                    }
                };

                bindModals();
                if (window.__modalInitInterval) clearInterval(window.__modalInitInterval);
                window.__modalInitInterval = setInterval(bindModals, 500);
            }

            if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', _initModalListeners);
            } else {
                _initModalListeners();
            }

            window.editPersistentStudent = async function (id) {
                let student = null;
                if (typeof id === 'number' || /^\d+$/.test(String(id || ''))) {
                    try {
                        const res = await apiFetch(`/api/students/${id}`);
                        if (res.ok) {
                            student = await res.json();
                        }
                    } catch (e) { }
                }
                if (!student) {
                    student = studentsRoster.find(s => s.id === id || s.roll === id || s.registerNumber === id);
                }
                if (!student) {
                    alert("Student not found on server!");
                    return;
                }
                document.getElementById('esId').value = student.id || student.roll;

                const dispName = _getStudentDisplayName(student);
                document.getElementById('esFirstName').value = dispName === '-' ? '' : dispName;
                document.getElementById('esLastName').value = student.rollNumber || '';

                document.getElementById('esRegNo').value = student.registerNumber || student.roll || '';
                document.getElementById('esEmail').value = student.email || '';
                document.getElementById('esCollegeEmail').value = student.collegeEmail || '';
                document.getElementById('esPhone').value = student.phone || '';
                document.getElementById('esParentPhone1').value = student.parentPhone1 || '';
                document.getElementById('esParentPhone2').value = student.parentPhone2 || '';

                let dept = '-', course = '-', sec = '-';
                if (student.department && student.department.name) dept = student.department.name;
                else if (student.dept) dept = student.dept;

                if (student.course && student.course.name) course = student.course.name;

                let secDisplay = student.section ? (student.section.sectionName || student.section.name) : (student.sec || '-');
                if (secDisplay && secDisplay !== '-') {
                    const parts = secDisplay.split(' ');
                    if (parts.length >= 3) {
                        if (!course || course === '-') course = parts[0];
                        if (!dept || dept === '-') dept = parts[1];
                        sec = parts.slice(2).join(' ');
                    } else {
                        sec = secDisplay;
                    }
                }

                document.getElementById('esDept').value = dept === '-' ? '' : dept;
                document.getElementById('esCourse').value = course === '-' ? '' : course;
                document.getElementById('esSection').value = sec === '-' ? '' : sec;
                document.getElementById('esSemester').value = student.semester || student.sem || '3';
                const resolvedResident = student.residentType || 'Day Scholar';
                document.getElementById('esResidentType').value = resolvedResident;
                document.getElementById('esHostelBlock').value = student.hostelBlock || '';
                document.getElementById('esRoomNumber').value = student.roomNumber || '';

                window._editStudentSourceModalId = null;
                try {
                    for (const srcId of ['manageStudentsModal', 'studentDetailsOnlyModal', 'viewCredentialsModal', 'manageRosterModal']) {
                        const srcEl = document.getElementById(srcId);
                        if (srcEl && srcEl.classList.contains('show')) {
                            window._editStudentSourceModalId = srcId;
                            const inst = bootstrap.Modal.getInstance(srcEl);
                            if (inst) inst.hide();
                        }
                    }
                } catch (e) { }

                const esHostelFields = document.getElementById('esHostelFields');
                if (esHostelFields) {
                    if (resolvedResident === 'Hosteller') esHostelFields.classList.remove('d-none');
                    else esHostelFields.classList.add('d-none');
                }

                const alertBox = document.getElementById('editStudentAlert');
                if (alertBox) alertBox.classList.add('d-none');

                const modalEl = document.getElementById('editStudentModal');
                if (modalEl) {
                    const modal = bootstrap.Modal.getOrCreateInstance(modalEl);
                    modal.show();
                }
            };

            window.submitEditStudentForm = async function (e) {
                const id = document.getElementById('esId').value;
                const fName = document.getElementById('esFirstName').value;
                const rollNoInput = document.getElementById('esLastName').value;
                const regNo = document.getElementById('esRegNo').value.replace(/\D/g, '').slice(0, 12);
                const email = document.getElementById('esEmail').value.trim();
                const collegeEmail = document.getElementById('esCollegeEmail').value.trim();
                const phone = document.getElementById('esPhone').value.trim();
                const parentPhone1 = document.getElementById('esParentPhone1').value.trim();
                const parentPhone2 = document.getElementById('esParentPhone2').value.trim();
                const residentType = document.getElementById('esResidentType').value.trim();
                const hostelBlock = residentType === 'Hosteller' ? document.getElementById('esHostelBlock').value.trim() : null;
                const roomNumber = residentType === 'Hosteller' ? document.getElementById('esRoomNumber').value.trim() : null;
                const deptId = document.getElementById('esDept').value.trim();
                const courseId = document.getElementById('esCourse').value.trim();
                const secId = document.getElementById('esSection').value.trim();
                const semester = document.getElementById('esSemester').value.trim();

                const alertBox = document.getElementById('editStudentAlert');
                const showEditErr = (msg, focusId) => {
                    if (alertBox) {
                        alertBox.classList.remove('d-none', 'alert-success');
                        alertBox.classList.add('alert-danger');
                        alertBox.innerText = msg;
                        alertBox.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
                    } else {
                        alert(msg);
                    }
                    if (focusId) document.getElementById(focusId)?.focus();
                };
                if (alertBox) alertBox.classList.add('d-none');

                const firstName = fName.trim();
                const lastName = '';
                const rollNumber = rollNoInput.trim();

                if (!firstName) { showEditErr('Name is required.', 'esFirstName'); return; }
                if (!rollNumber) { showEditErr('Roll Number is required.', 'esLastName'); return; }
                if (!/^\d{12}$/.test(regNo)) {
                    showEditErr('Register Number must be a 12-digit integer number (digits 0-9 only).', 'esRegNo');
                    return;
                }
                if (!collegeEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(collegeEmail)) {
                    showEditErr('Valid College Email is required.', 'esCollegeEmail');
                    return;
                }
                if (!parentPhone1) { showEditErr('Parent Phone 1 is required.', 'esParentPhone1'); return; }
                if (!residentType) { showEditErr('Resident Type is required.', 'esResidentType'); return; }
                if (residentType === 'Hosteller' && (!hostelBlock || !roomNumber)) {
                    showEditErr('Hostel Block and Room Number are required for Hostellers.', 'esHostelBlock');
                    return;
                }
                if (!deptId) { showEditErr('Department is required.', 'esDept'); return; }
                if (!secId) { showEditErr('Section is required.', 'esSection'); return; }
                const semNum = parseInt(semester, 10);
                if (!semNum || semNum < 1 || semNum > 8) {
                    showEditErr('Semester must be between 1 and 8.', 'esSemester');
                    return;
                }

                const deptCourseMap = { 'CSE': 'BTECH-CSE', 'IT': 'BTECH-IT', 'AI&DS': 'BTECH-AIDS', 'AI&ML': 'BTECH-AIML', 'ECE': 'BTECH-ECE' };
                const actualCourseId = (courseId && !/^(I|II|III|IV|[1-4])$/i.test(courseId))
                    ? courseId
                    : (deptCourseMap[deptId.toUpperCase()] || deptCourseMap[deptId] || ('BTECH-' + deptId.toUpperCase()));
                const fullSectionName = buildCanonicalStudentSection(courseId, deptId, secId, semester);

                const payload = {
                    firstName: firstName, lastName: lastName, rollNumber: rollNumber, registerNumber: regNo,
                    email: email || collegeEmail, collegeEmail: collegeEmail, phone: phone,
                    parentPhone1: parentPhone1, parentPhone2: parentPhone2 || null, residentType: residentType,
                    hostelBlock: hostelBlock, roomNumber: roomNumber, semester: semNum,
                    department: { name: deptId }, course: { name: actualCourseId }, section: { sectionName: fullSectionName }
                };

                try {
                    const res = await apiFetch('/api/students/' + id, { method: 'PUT', body: JSON.stringify(payload) });
                    if (res.ok) {
                        if (alertBox) {
                            alertBox.classList.remove('d-none', 'alert-danger');
                            alertBox.classList.add('alert-success');
                            alertBox.innerText = 'Student updated successfully!';
                        }
                        if (typeof showToast === 'function') {
                            showToast('Student Updated', `${firstName} (${regNo}) saved to database.`, 'success');
                        }
                        if (typeof loadRecentStudents === 'function') await loadRecentStudents();
                        if (window.renderCredentialsList && document.getElementById('viewCredentialsModal')?.classList.contains('show')) {
                            await window.renderCredentialsList();
                        }
                        if (currentUserRole === 'STUDENT' && typeof window.loadStudentDashboard === 'function') {
                            window.loadStudentDashboard();
                        }
                        setTimeout(() => {
                            const modalEl = document.getElementById('editStudentModal');
                            const modal = bootstrap.Modal.getInstance(modalEl);
                            if (modal) modal.hide();
                            const srcId = window._editStudentSourceModalId;
                            window._editStudentSourceModalId = null;
                            if (srcId) {
                                const srcEl = document.getElementById(srcId);
                                if (srcEl) {
                                    bootstrap.Modal.getOrCreateInstance(srcEl).show();
                                    if (srcId === 'studentDetailsOnlyModal' && window.openStudentDetailsModal) {
                                        window.openStudentDetailsModal(document.getElementById('studentSearchInput')?.value || '');
                                    } else if (srcId === 'viewCredentialsModal' && window.renderCredentialsList) {
                                        window.renderCredentialsList();
                                    }
                                }
                            }
                        }, 600);
                    } else {
                        let msg = 'Failed to update student.';
                        try {
                            const errJson = await res.json();
                            if (errJson && errJson.error) msg = errJson.error;
                        } catch (_) {
                            const txt = await res.text().catch(() => '');
                            if (txt) msg = txt;
                        }
                        showEditErr(msg);
                    }
                } catch (err) {
                    console.error(err);
                    alertBox.classList.add('alert-danger');
                    alertBox.innerText = 'Error connecting to backend.';
                }
            };

            window.initAdminViewEditTimetableModal = function () {
                const deptSelect = document.getElementById('avtDeptSelect');
                if (!deptSelect) return;

                // Extract unique departments from activeSections, filtering out junk values
                const depts = [...new Set(activeSections.map(s => s.dept))]
                    .filter(d => d && d !== 'Select Department...' && d.trim() !== '')
                    .sort();

                deptSelect.innerHTML = '<option value="">Select Department...</option>' +
                    depts.map(d => `<option value="${d}">${d}</option>`).join('');

                document.getElementById('avtSectionSelect').innerHTML = '<option value="">Select Department First...</option>';
            };

            window.avtDeptChanged = function (deptName) {
                const sectionSelect = document.getElementById('avtSectionSelect');
                if (!sectionSelect) return;

                if (!deptName || deptName === 'Select Department...') {
                    sectionSelect.innerHTML = '<option value="">Select Department First...</option>';
                    return;
                }

                const sections = activeSections.filter(s => s.dept === deptName).sort((a, b) => a.name.localeCompare(b.name));
                sectionSelect.innerHTML = '<option value="">Select Section...</option>' +
                    sections.map(s => `<option value="${s.name}">${s.name}</option>`).join('');
            };

            let builderTtColumns = [];

            function _isLegacyStaleCollegeSchedule(cols) {
                return Array.isArray(cols) && cols.some(c =>
                    (c.key === 'P4' && c.defTime === '12.15 - 01.15') ||
                    (c.key === 'P6' && c.defTime === '03.30 - 04.20') ||
                    (c.key === 'P7' && c.defTime === '04.20 - 05.10')
                );
            }

            function loadBuilderTtColumns() {
                const parsed = JSON.parse(localStorage.getItem('builder_tt_cols') || 'null');
                if (parsed && Array.isArray(parsed) && parsed.length > 0 && !_isLegacyStaleCollegeSchedule(parsed)) {
                    builderTtColumns = parsed;
                } else {
                    builderTtColumns = [
                        { key: 'P1', label: 'Period 1', isBreak: false, defTime: '08.40 - 09.40' },
                        { key: 'P2', label: 'Period 2', isBreak: false, defTime: '09.40 - 10.40' },
                        { key: 'TEA', label: 'Tea Break', isBreak: true, defTime: '10.40 - 11.00' },
                        { key: 'P3', label: 'Period 3', isBreak: false, defTime: '11.00 - 12.00' },
                        { key: 'P4', label: 'Period 4', isBreak: false, defTime: '12.00 - 01.00' },
                        { key: 'LUNCH', label: 'Lunch Break', isBreak: true, defTime: '01.00 - 01.40' },
                        { key: 'P5', label: 'Period 5', isBreak: false, defTime: '01.40 - 02.30' },
                        { key: 'ACT', label: 'Activity', isBreak: false, defTime: 'Activity' },
                        { key: 'P6', label: 'Period 6', isBreak: false, defTime: '02.30 - 03.20' },
                        { key: 'P7', label: 'Period 7', isBreak: false, defTime: '03.20 - 04.10' }
                    ];
                }
            }

            function saveBuilderTtColumns() {
                localStorage.setItem('builder_tt_cols', JSON.stringify(builderTtColumns));
            }

            window.addBuilderPeriodCol = function () {
                const newIdx = builderTtColumns.length + 1;
                const newKey = 'P' + newIdx + '_' + Date.now().toString().slice(-4);
                builderTtColumns.push({
                    key: newKey,
                    label: 'Period ' + newIdx,
                    isBreak: false,
                    defTime: '00.00 - 00.00'
                });
                saveBuilderTtColumns();
                if (window.currentTimetableSection) window.renderTimetableBuilderGrid(window.currentTimetableSection);
            };

            window.swapBuilderCol = function (idx, dir) {
                if (idx + dir < 0 || idx + dir >= builderTtColumns.length) return;
                const temp = builderTtColumns[idx];
                builderTtColumns[idx] = builderTtColumns[idx + dir];
                builderTtColumns[idx + dir] = temp;
                saveBuilderTtColumns();
                if (window.currentTimetableSection) window.renderTimetableBuilderGrid(window.currentTimetableSection);
            };

            window.removeBuilderCol = function (idx) {
                if (confirm('Are you sure you want to remove this period column?')) {
                    builderTtColumns.splice(idx, 1);
                    saveBuilderTtColumns();
                    if (window.currentTimetableSection) window.renderTimetableBuilderGrid(window.currentTimetableSection);
                }
            };

            window.updateBuilderColLabel = function (idx, val) {
                builderTtColumns[idx].label = val;
                saveBuilderTtColumns();
            };

            window.renderTimetableBuilderGrid = function (section) {
                const thead = document.getElementById('ttBuilderHead');
                const tbody = document.getElementById('ttBuilderGrid');
                if (!tbody || !thead) return;
                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

                const savedDataStr = localStorage.getItem(`sece_tt_built_${section}`);
                let savedData = null;
                if (savedDataStr) {
                    try { savedData = JSON.parse(savedDataStr); } catch (e) { }
                }
                if ((!savedData || !savedData.grid) && Array.isArray(window.currentTimetableEntries)) {
                    const secEntries = window.currentTimetableEntries.filter(
                        e => String(e.sectionName || '').trim().toLowerCase() === String(section).trim().toLowerCase()
                    );
                    if (secEntries.length > 0) {
                        savedData = savedData || { advisor: '', tutors: '', headers: {}, grid: {} };
                        savedData.grid = savedData.grid || {};
                        secEntries.forEach(entry => {
                            if (!entry.day || !entry.slotNumber) return;
                            const dGrid = savedData.grid[entry.day] || (savedData.grid[entry.day] = {});
                            const key = entry.slotNumber === 8 ? 'ACT' : ('P' + entry.slotNumber);
                            const sub = entry.subjectName || entry.subjectCode || '';
                            const fac = entry.assignedFaculty || entry.teacherName || '';
                            const ven = entry.assignedVenue || entry.roomNumber || entry.labName || '';
                            if (sub) dGrid[key] = [sub, fac, ven].filter(Boolean).join(', ');
                        });
                    }
                }

                document.getElementById('ttBuildAdvisor').value = (savedData && savedData.advisor) ? savedData.advisor : '';
                document.getElementById('ttBuildTutors').value = (savedData && savedData.tutors) ? savedData.tutors : '';

                loadBuilderTtColumns();
                const headers = (savedData && savedData.headers) ? savedData.headers : {};

                let headHtml = `<tr><th style="width: 90px;">Day</th>`;
                builderTtColumns.forEach((col, i) => {
                    const val = headers[col.key] || col.defTime;
                    const colorClass = (col.isBreak && col.key !== 'ACT') ? 'text-warning' : '';

                    headHtml += `<th class="${colorClass}">
            <input type="text" style="background:transparent; border:none; color:inherit; text-align:center; font-weight:bold; width:100%; margin-top:8px" value="${col.label.replace(/"/g, '&quot;')}" onchange="updateBuilderColLabel(${i}, this.value)" />
            <div class="d-flex justify-content-between px-1 mb-1 mt-1 text-muted" style="font-size: 0.75rem;">
                ${i > 0 ? `<i class="fa-solid fa-caret-left" style="cursor:pointer" onclick="swapBuilderCol(${i}, -1)"></i>` : `<span></span>`}
                <i class="fa-solid fa-trash text-danger" style="cursor:pointer" onclick="removeBuilderCol(${i})"></i>
                ${i < builderTtColumns.length - 1 ? `<i class="fa-solid fa-caret-right" style="cursor:pointer" onclick="swapBuilderCol(${i}, 1)"></i>` : `<span></span>`}
            </div>
            <input type="text" id="ttBuildHdr_${col.key}" class="form-control form-control-sm bg-dark text-white border-secondary text-center ${colorClass}" style="font-size: 0.75rem; padding: 0.2rem" value="${val.replace(/"/g, '&quot;')}" />
        </th>`;
                });
                headHtml += `</tr>`;
                thead.innerHTML = headHtml;

                let html = '';
                days.forEach(day => {
                    html += `<tr><td class="align-middle text-white fw-bold">${day}</td>`;
                    builderTtColumns.forEach(col => {
                        if (col.isBreak && col.key !== 'ACT') {
                            html += `<td class="align-middle text-muted small text-center">${col.label.toUpperCase()}</td>`;
                        } else {
                            const val = (savedData && savedData.grid && savedData.grid[day] && savedData.grid[day][col.key]) ? savedData.grid[day][col.key] : '';
                            html += `<td><input type="text" id="ttb_${day}_${col.key}" class="form-control form-control-sm bg-dark text-white border-secondary text-center" value="${val.replace(/"/g, '&quot;')}" /></td>`;
                        }
                    });
                    html += `</tr>`;
                });
                tbody.innerHTML = html;
            };

            window.saveTimetableBuilder = async function () {
                const section = window.currentTimetableSection;
                if (!section) return;
                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                const data = {
                    advisor: document.getElementById('ttBuildAdvisor').value.trim(),
                    tutors: document.getElementById('ttBuildTutors').value.trim(),
                    metadata: {
                        batch: window.currentTimetableBatch || '2024',
                        year: window.currentTimetableYear || '2',
                        semester: window.currentTimetableSemester || '3'
                    },
                    headers: {},
                    grid: {}
                };

                loadBuilderTtColumns();
                builderTtColumns.forEach(col => {
                    const hEl = document.getElementById(`ttBuildHdr_${col.key}`);
                    if (hEl) data.headers[col.key] = hEl.value.trim();
                });

                days.forEach(day => {
                    data.grid[day] = {};
                    builderTtColumns.forEach(col => {
                        if (!col.isBreak || col.key === 'ACT') {
                            const el = document.getElementById(`ttb_${day}_${col.key}`);
                            if (el) data.grid[day][col.key] = el.value.trim();
                        }
                    });
                });

                const builderAlertEl = document.getElementById('ttBuilderConflictAlert');
                if (builderAlertEl) {
                    builderAlertEl.className = 'alert alert-danger py-2 px-3 small d-none mt-2 mb-0';
                    builderAlertEl.textContent = '';
                }

                // Pre-check client conflict catalog before overwriting
                if (typeof window.findGridFacultyConflicts === 'function') {
                    const localConflicts = window.findGridFacultyConflicts(data.grid, section);
                    if (localConflicts.length > 0) {
                        const msg = localConflicts.map(c => c.message).join(' | ');
                        if (builderAlertEl) {
                            builderAlertEl.className = 'alert alert-danger py-2 px-3 small mt-2 mb-0';
                            builderAlertEl.innerHTML = `<i class="fa-solid fa-triangle-exclamation me-1"></i><strong>Faculty Already Assigned:</strong> ${msg}`;
                        }
                        showToast('Faculty Already Assigned', localConflicts[0].message, 'danger');
                        return;
                    }
                }

                try {
                    const res = await apiFetch('/api/timetable/save-manual', {
                        method: 'POST',
                        body: JSON.stringify({
                            section: section,
                            semester: parseInt(data.metadata.semester, 10) || 3,
                            grid: data.grid
                        })
                    });
                    if (res && res.ok) {
                        const resData = await res.json();
                        localStorage.setItem(`sece_tt_built_${section}`, JSON.stringify(data));
                        localStorage.removeItem('class_tt_' + section);
                        if (typeof window.invalidateTtSuggestionCatalog === 'function') window.invalidateTtSuggestionCatalog(true);
                        showToast('Success', resData.message || `Timetable for ${section} saved to database!`);
                    } else if (res && res.status === 409) {
                        const errData = await res.json().catch(() => ({}));
                        const errMsg = errData.error || 'Selected faculty is already assigned to another class for this period.';
                        if (builderAlertEl) {
                            builderAlertEl.className = 'alert alert-danger py-2 px-3 small mt-2 mb-0';
                            builderAlertEl.innerHTML = `<i class="fa-solid fa-triangle-exclamation me-1"></i><strong>Faculty Already Assigned:</strong> ${errMsg}`;
                        }
                        showToast('Faculty Already Assigned', errMsg, 'danger');
                        return;
                    } else {
                        localStorage.setItem(`sece_tt_built_${section}`, JSON.stringify(data));
                        localStorage.removeItem('class_tt_' + section);
                        showToast('Saved Locally', `Timetable for ${section} saved locally (database sync returned an error).`, 'warning');
                    }
                } catch (err) {
                    console.warn('Failed to save to Database:', err);
                    localStorage.setItem(`sece_tt_built_${section}`, JSON.stringify(data));
                    localStorage.removeItem('class_tt_' + section);
                    showToast('Saved Locally', `Timetable for ${section} saved locally.`, 'warning');
                }

                const modalEl = bootstrap.Modal.getInstance(document.getElementById('timetableBuilderModal'));
                if (modalEl) modalEl.hide();

                timetableData = loadSavedTimetable();
                if (typeof window.loadTimetableData === 'function') await window.loadTimetableData();
                if (typeof window.syncFacultyPersonalTtFromBackend === 'function') {
                    await window.syncFacultyPersonalTtFromBackend();
                    if (typeof window.renderFacultyPersonalTT === 'function') window.renderFacultyPersonalTT();
                }
                if (currentSection === section || !currentSection) {
                    currentSection = section;
                    renderTimetableGrid();
                    renderCourseRefTable();
                }
            };

            window.submitAdminViewEditTimetable = function () {
                const batch = document.getElementById('avtBatchInput').value;
                const dept = document.getElementById('avtDeptSelect').value;
                const section = document.getElementById('avtSectionSelect').value;
                const year = document.getElementById('avtYearSelect').value;
                const semester = document.getElementById('avtSemesterSelect').value;

                if (!batch || !dept || !section || !year || !semester) {
                    alert("Please fill all fields."); return;
                }
                window.currentTimetableBatch = batch;
                window.currentTimetableDept = dept;
                window.currentTimetableSection = section;
                window.currentTimetableYear = year;
                window.currentTimetableSemester = semester;

                window.renderTimetableBuilderGrid(section);
                const selectionModalEl = bootstrap.Modal.getInstance(document.getElementById('adminViewEditTimetableModal'));
                if (selectionModalEl) selectionModalEl.hide();
                const builderModalEl = new bootstrap.Modal(document.getElementById('timetableBuilderModal'));
                builderModalEl.show();
            };

            window.openShareAppModal = function () {
                const url = window.location.origin + '/';
                const linkInput = document.getElementById('shareAppLinkInput');
                if (linkInput) linkInput.value = url;
                const qrImg = document.getElementById('loginQrCodeImage');
                if (qrImg) qrImg.src = `https://api.qrserver.com/v1/create-qr-code/?size=160x160&data=${encodeURIComponent(url)}&color=000000&bgcolor=ffffff`;
                const modalEl = document.getElementById('shareAppModal');
                if (modalEl) new bootstrap.Modal(modalEl).show();
            };
            window.shareViaWhatsApp = function () {
                const text = `Check out this Smart Timetable platform: ${window.location.origin + '/'}`;
                window.open(`https://api.whatsapp.com/send?text=${encodeURIComponent(text)}`, '_blank');
            };
            window.shareViaMessage = function () {
                const text = `Check out this Smart Timetable platform: ${window.location.origin + '/'}`;
                const separator = (/iPad|iPhone|iPod/.test(navigator.userAgent) && !window.MSStream) ? '&' : '?';
                window.open(`sms:${separator}body=${encodeURIComponent(text)}`, '_self');
            };
            window.shareViaWebAPI = function () {
                if (navigator.share) {
                    navigator.share({ title: 'Smart Timetable Platform', text: 'Check out this platform!', url: window.location.origin + '/' }).catch(e => console.warn(e));
                } else {
                    const linkInput = document.getElementById('shareAppLinkInput');
                    if (linkInput) { linkInput.select(); document.execCommand('copy'); alert('Link copied!'); }
                }
            };


            /* replaced */

            window.deptChanged = function (dept) {
                currentDept = dept;
                localStorage.setItem('sece_last_viewed_dept', dept);
                populateSectionSelects();
                currentSection = '';
                localStorage.removeItem('sece_last_viewed_section');
                renderTimetableGrid();
            };

            window.sectionChanged = function (sec) {
                currentSection = sec;
                localStorage.setItem('sece_last_viewed_section', sec);
                renderTimetableGrid();
            };

            const _INVALID_TT_FILE_MSG = 'Not a valid timetable file or supported timetable format. Please upload a valid timetable PDF or image.';

            function _isSupportedTtUploadFile(file) {
                if (!file) return false;
                const name = String(file.name || '').toLowerCase();
                const type = String(file.type || '').toLowerCase();
                if (type === 'application/pdf' || name.endsWith('.pdf')) return true;
                if (type.startsWith('image/')) {
                    return /png|jpe?g|webp|gif/.test(type);
                }
                return /\.(png|jpe?g|webp|gif)$/i.test(name);
            }

            function _validateExtractedTimetableData(ttData) {
                if (!ttData || typeof ttData !== 'object') {
                    return { valid: false, daysWithPeriods: 0, totalPeriods: 0 };
                }
                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                let daysWithPeriods = 0;
                let totalPeriods = 0;
                days.forEach(day => {
                    const periods = Array.isArray(ttData[day]) ? ttData[day] : [];
                    let dayHasPeriod = false;
                    periods.forEach(item => {
                        const sub = item && item.sub ? String(item.sub).trim() : '';
                        const upper = sub.toUpperCase();
                        if (sub && upper !== 'FREE' && upper !== 'BREAK' && sub !== '-') {
                            totalPeriods++;
                            dayHasPeriod = true;
                        }
                    });
                    if (dayHasPeriod) daysWithPeriods++;
                });
                return {
                    valid: daysWithPeriods >= 2 && totalPeriods >= 2,
                    daysWithPeriods,
                    totalPeriods
                };
            }

            window.importTimetableImage = async function (event) {
                const file = event.target.files[0];
                if (!file) return;

                if (!_isSupportedTtUploadFile(file)) {
                    showToast('Invalid Timetable File', _INVALID_TT_FILE_MSG, 'danger');
                    alert(_INVALID_TT_FILE_MSG);
                    event.target.value = '';
                    return;
                }

                showToast('Scanning timetable...', 'Sending file to AI for processing. Please wait...', 'info');

                const formData = new FormData();
                formData.append('file', file);

                try {
                    const response = await fetch('/api/timetable/upload-image', {
                        method: 'POST',
                        body: formData
                    });

                    if (!response.ok) {
                        let errText = await response.text();
                        try {
                            const errJson = JSON.parse(errText);
                            if (errJson && errJson.error) {
                                errText = errJson.error;
                            }
                        } catch (e) { }
                        throw new Error(errText || _INVALID_TT_FILE_MSG);
                    }

                    const jsonText = await response.text();
                    let data;
                    try {
                        data = JSON.parse(jsonText);
                    } catch (e) {
                        throw new Error(_INVALID_TT_FILE_MSG);
                    }

                    if (data && !data.data && data.needsClientOcr && data.previewImage) {
                        data.data = await _extractGridViaClientOcr(data.previewImage);
                    }

                    const validation = _validateExtractedTimetableData(data && data.data);
                    if (validation.valid) {
                        const ttData = data.data;
                        const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                        let totalEntries = 0;
                        days.forEach(day => {
                            if (ttData[day]) {
                                const periods = ttData[day];
                                for (let p = 1; p <= 7; p++) {
                                    const inputId = `ttb_${day}_P${p}`;
                                    const input = document.getElementById(inputId);
                                    if (input) {
                                        const per = periods[p - 1];
                                        if (per && per.sub && per.sub.toUpperCase() !== 'FREE' && per.sub.toUpperCase() !== 'BREAK') {
                                            let val = per.sub;
                                            if (per.faculty) val += `, ${per.faculty}`;
                                            if (per.venue) val += `, ${per.venue}`;
                                            input.value = val;
                                            totalEntries++;
                                        } else {
                                            input.value = '';
                                        }
                                    }
                                }
                            }
                        });
                        showToast('Image Scan Completed', `Timetable detected. Please verify the imported data. Total: ${totalEntries} timetable entries`, 'success');
                    } else {
                        throw new Error(_INVALID_TT_FILE_MSG);
                    }

                } catch (err) {
                    console.error("AI Upload Error:", err);
                    const errorMsg = (err && err.message) ? err.message : _INVALID_TT_FILE_MSG;
                    showToast('Invalid Timetable File', errorMsg, 'danger');
                    alert(errorMsg);
                }

                // Reset the input so it can be used again
                event.target.value = '';
            };

            window.importTimetableExcel = async function (event) {
                const file = event.target.files?.[0];
                if (!file) return;

                const section = window.currentTimetableSection || (typeof currentSection !== 'undefined' ? currentSection : '');
                if (!section) {
                    alert("Please open a specific timetable section before importing.");
                    event.target.value = '';
                    return;
                }

                try {
                    if (!_isSupportedExcelUpload(file)) {
                        throw new Error('Invalid file uploaded for Class Timetable. Please select a valid .xlsx, .xls, or .csv file.');
                    }
                    if (typeof XLSX !== 'undefined') {
                        const { rows, matrix } = await _readExcelTable(file);
                        _validateExcelUploadSchema('TIMETABLE', file, rows, matrix);
                    }

                    const semester = parseInt(window.currentTimetableSemester || '3', 10) || 3;
                    const formData = new FormData();
                    formData.append('file', file);
                    formData.append('section', section);
                    formData.append('semester', String(semester));

                    showToast('Uploading Excel', 'Extracting timetable and saving to database...', 'info');

                    const token = localStorage.getItem('jwt_token');
                    const headers = token ? { 'Authorization': 'Bearer ' + token } : {};
                    const response = await fetch('/api/timetable/import-excel', {
                        method: 'POST',
                        headers,
                        body: formData
                    });

                    const rawText = await response.text();
                    let json = {};
                    try { json = rawText ? JSON.parse(rawText) : {}; } catch (e) { }

                    if (!response.ok) {
                        throw new Error(json.error || json.message || `Server returned HTTP ${response.status}`);
                    }

                    const gridData = json.grid;
                    if (!gridData) throw new Error("No grid data returned from server.");

                    const daysList = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                    daysList.forEach(day => {
                        const rowData = gridData[day] || {};
                        for (let p = 1; p <= 7; p++) {
                            const inputId = `ttb_${day}_P${p}`;
                            const input = document.getElementById(inputId);
                            if (input) {
                                input.value = rowData[`P${p}`] !== undefined ? rowData[`P${p}`] : '';
                            }
                        }
                    });

                    localStorage.removeItem('class_tt_' + section);
                    if (typeof window.loadTimetableData === 'function') await window.loadTimetableData();
                    if (typeof renderTimetableGrid === 'function') renderTimetableGrid();
                    if (typeof window.renderFacultyPersonalTT === 'function') window.renderFacultyPersonalTT();
                    if (typeof window.invalidateTtSuggestionCatalog === 'function') {
                        window.invalidateTtSuggestionCatalog(true);
                    }

                    showToast(
                        (json.entriesSaved || 0) > 0 ? 'Excel Imported Successfully' : 'Excel Checked (Duplicates / Existing Skipped)',
                        json.message || 'Timetable updated in database and UI refreshed.',
                        (json.entriesSaved || 0) > 0 ? 'success' : 'warning'
                    );

                } catch (error) {
                    console.error('Error importing Excel via API:', error);
                    const msg = error?.message || 'Invalid file uploaded for Class Timetable.';
                    showToast('Invalid Excel File', msg, 'danger');
                    alert(msg);
                } finally {
                    event.target.value = '';
                }
            };

            window.fetchStudentDynamicDashboard = async function () {
                try {
                    const token = localStorage.getItem("jwt_token");
                    if (!token) return;

                    const response = await fetch("/api/student/dashboard/current", {
                        headers: {
                            "Authorization": "Bearer " + token
                        }
                    });

                    if (response.status === 401) {
                        if (window.dynamicDashboardInterval) {
                            clearInterval(window.dynamicDashboardInterval);
                            window.dynamicDashboardInterval = null;
                        }
                        return;
                    }
                    if (!response.ok) return;

                    const data = await response.json();

                    const dynContainer = document.getElementById("studentDynamicDashboard");
                    if (dynContainer) dynContainer.classList.remove("d-none");

                    if (data.status === "NO_PROFILE") {
                        if (document.getElementById("dynCurrentName")) document.getElementById("dynCurrentName").innerText = "Profile Incomplete";
                        if (document.getElementById("dynCurrentSubject")) {
                            document.getElementById("dynCurrentSubject").innerText = data.message;
                            document.getElementById("dynCurrentSubject").classList.replace("text-warning", "text-danger");
                        }
                        if (document.getElementById("dynCurrentFaculty")) document.getElementById("dynCurrentFaculty").parentElement.style.display = "none";
                        if (document.getElementById("dynCurrentRoom")) document.getElementById("dynCurrentRoom").parentElement.style.display = "none";
                        return;
                    }

                    // Populate Profile Info & bind Student's exact section (never keep another class from localStorage)
                    if (data.student && document.getElementById("dynStudentProfile")) {
                        document.getElementById("dynStudentProfile").innerHTML = `<i class="fa-solid fa-graduation-cap me-1"></i>${data.student.year} Yr ${data.student.department} - Sec ${data.student.section}`;

                        const secName = data.student.fullSectionName || data.student.section;
                        if (secName) {
                            const changed = currentSection !== secName;
                            currentSection = secName;
                            window.currentSection = secName;
                            localStorage.setItem('sece_last_viewed_section', secName);
                            const ttTitleHeader = document.getElementById('ttTitleHeader');
                            if (ttTitleHeader) ttTitleHeader.innerText = secName;
                            if (changed) {
                                window.updateBannerHeaders?.(secName);
                                renderTimetableGrid();
                                renderCourseRefTable();
                            }
                        }
                    }

                    // Handle HOLIDAY or AFTER/BEFORE college
                    const statusBox = document.getElementById("dynCurrentStatusMessage");
                    const statusText = document.getElementById("dynStatusText");
                    const detailsBox = document.getElementById("dynCurrentDetails");
                    const nameBox = document.getElementById("dynCurrentName");
                    const timeBox = document.getElementById("dynCurrentTime");
                    const nextBadge = document.getElementById("dynNextPeriodBadge");
                    const nextText = document.getElementById("dynNextPeriodText");

                    if (detailsBox) detailsBox.classList.add("d-none");
                    if (statusBox) statusBox.classList.add("d-none");
                    if (nextBadge) nextBadge.classList.add("d-none");
                    if (nameBox) nameBox.innerText = data.status.replace(/_/g, " ");
                    if (timeBox) timeBox.innerText = "--:--";

                    window.currentStudentSemester = data.student?.semester || null;
                    window.awaitingStudentTimetable = Boolean(data.awaitingTimetable);

                    if (data.awaitingTimetable) {
                        if (statusBox) statusBox.classList.remove("d-none");
                        if (statusText) {
                            statusText.innerText = "AWAITING NEW TT";
                            statusText.className = "fw-bold mb-0 text-warning";
                        }
                        if (nameBox) nameBox.innerText = "New Semester Timetable Not Assigned Yet";
                        if (timeBox) timeBox.innerText = data.student?.semester ? `Semester ${data.student.semester}` : "Pending Admin Assignment";
                        if (window.currentTimetableEntriesLoaded && typeof renderTimetableGrid === 'function') {
                            renderTimetableGrid();
                        }
                    } else if (data.status === "HOLIDAY" || data.status === "BEFORE_COLLEGE" || data.status === "AFTER_COLLEGE") {
                        if (statusBox) statusBox.classList.remove("d-none");
                        if (statusText) {
                            statusText.innerText = data.status === "HOLIDAY" ? "Holiday! No Classes" : (data.status === "BEFORE_COLLEGE" ? "Classes haven't started yet" : "Classes are over for today");
                            statusText.className = "fw-bold mb-0 text-success";
                        }
                    } else if (data.status === "CURRENT_PERIOD") {
                        if (detailsBox) detailsBox.classList.remove("d-none");
                        if (nameBox) nameBox.innerText = data.currentPeriod.name;
                        if (timeBox) timeBox.innerText = `${data.currentPeriod.startTime} - ${data.currentPeriod.endTime}`;
                        if (document.getElementById("dynCurrentSubject")) {
                            document.getElementById("dynCurrentSubject").innerText = data.currentPeriod.subject;
                            document.getElementById("dynCurrentSubject").className = "fw-bold mb-3 text-warning";
                        }
                        if (document.getElementById("dynCurrentFaculty")) document.getElementById("dynCurrentFaculty").innerText = data.currentPeriod.faculty || "TBA";
                        if (document.getElementById("dynCurrentRoom")) document.getElementById("dynCurrentRoom").innerText = data.currentPeriod.room || "TBA";
                    } else if (data.status === "NO_CLASS") {
                        if (statusBox) statusBox.classList.remove("d-none");
                        if (statusText) {
                            statusText.innerText = "FREE HOUR";
                            statusText.className = "fw-bold mb-0 text-info";
                        }
                        if (nameBox) nameBox.innerText = data.currentPeriod.name;
                        if (timeBox) timeBox.innerText = `${data.currentPeriod.startTime} - ${data.currentPeriod.endTime}`;
                    } else {
                        // Breaks (TEA_BREAK, LUNCH_BREAK, ACTIVITY)
                        if (statusBox) statusBox.classList.remove("d-none");
                        if (statusText) {
                            statusText.innerText = data.status.replace(/_/g, " ");
                            statusText.className = "fw-bold mb-0 text-warning";
                        }
                        if (nameBox) nameBox.innerText = "Break Time";
                        if (data.currentPeriod && timeBox) {
                            timeBox.innerText = `${data.currentPeriod.startTime} - ${data.currentPeriod.endTime}`;
                        }
                    }

                    if (data.nextPeriod) {
                        if (nextBadge) nextBadge.classList.remove("d-none");
                        if (nextText) nextText.innerText = `${data.nextPeriod.name}: ${data.nextPeriod.subject}`;
                    }

                    // Populate Today's Timetable List
                    const ttList = document.getElementById("dynTodayTimetableList");
                    if (ttList) {
                        ttList.innerHTML = "";
                        if (data.todayTimetable && data.todayTimetable.length > 0) {
                            data.todayTimetable.forEach(p => {
                                const li = document.createElement("li");
                                li.className = "list-group-item bg-dark text-white border-secondary d-flex justify-content-between align-items-center";

                                let isCurrent = false;
                                if (data.currentPeriod && data.currentPeriod.name === p.name) isCurrent = true;

                                if (isCurrent) {
                                    li.classList.replace("bg-dark", "bg-primary");
                                    li.classList.add("bg-gradient");
                                }

                                const timeSpan = `<span class="badge ${isCurrent ? "bg-light text-dark" : "bg-secondary"} me-2">${p.startTime}</span>`;
                                const subjectName = p.subject === "FREE" ? `<span class="text-muted">FREE</span>` : p.subject;

                                li.innerHTML = `<div>${timeSpan} <span class="fw-bold">${subjectName}</span></div>
                                    <div class="small ${isCurrent ? "text-light" : "text-info"}">${p.room || ""}</div>`;
                                ttList.appendChild(li);
                            });
                        } else {
                            ttList.innerHTML = "<li class='list-group-item bg-dark text-muted text-center py-3 border-secondary small'>No schedule available for today.</li>";
                        }
                    }

                } catch (e) {
                    console.error("Failed to fetch student dynamic dashboard", e);
                }
            };

            // Poll student live period card every 30 seconds while on /student
            if (window.dynamicDashboardInterval) clearInterval(window.dynamicDashboardInterval);
            window.dynamicDashboardInterval = setInterval(() => {
                if (window.location.pathname === '/student' && localStorage.getItem("sece_logged_in_role") === "STUDENT") {
                    if (typeof window.fetchStudentDynamicDashboard === 'function') {
                        window.fetchStudentDynamicDashboard();
                    }
                }
            }, 30000);



            let facultyTtColumns = [];

            function loadFacultyTtColumns(savedObj) {
                const saved = localStorage.getItem('faculty_tt_cols_' + _getFacultyTTKey());
                let parsed = null;
                if (saved) {
                    try {
                        parsed = JSON.parse(saved);
                    } catch (e) {
                        console.error('Error parsing faculty_tt_cols', e);
                    }
                }

                if (parsed && Array.isArray(parsed) && parsed.length > 0 && !_isLegacyStaleCollegeSchedule(parsed)) {
                    facultyTtColumns = parsed;
                } else {
                    facultyTtColumns = [
                        { key: 'P1', label: 'Period 1', isBreak: false, defTime: '08.40 - 09.40' },
                        { key: 'P2', label: 'Period 2', isBreak: false, defTime: '09.40 - 10.40' },
                        { key: 'TEA', label: 'Tea Break', isBreak: true, defTime: '10.40 - 11.00' },
                        { key: 'P3', label: 'Period 3', isBreak: false, defTime: '11.00 - 12.00' },
                        { key: 'P4', label: 'Period 4', isBreak: false, defTime: '12.00 - 01.00' },
                        { key: 'LUNCH', label: 'Lunch Break', isBreak: true, defTime: '01.00 - 01.40' },
                        { key: 'P5', label: 'Period 5', isBreak: false, defTime: '01.40 - 02.30' },
                        { key: 'ACT', label: 'Activity', isBreak: false, defTime: 'Activity' },
                        { key: 'P6', label: 'Period 6', isBreak: false, defTime: '02.30 - 03.20' },
                        { key: 'P7', label: 'Period 7', isBreak: false, defTime: '03.20 - 04.10' }
                    ];
                }
                if (savedObj && typeof savedObj === 'object') {
                    const knownColKeys = new Set(facultyTtColumns.map(c => c.key));
                    Object.keys(savedObj).forEach(dayKey => {
                        const dObj = savedObj[dayKey];
                        if (!dObj || typeof dObj !== 'object' || Array.isArray(dObj) || dayKey.startsWith('_')) return;
                        Object.keys(dObj).forEach(k => {
                            if (!knownColKeys.has(k) && String(dObj[k] || '').trim()) {
                                knownColKeys.add(k);
                                facultyTtColumns.push({
                                    key: k,
                                    label: k === 'ACT' ? 'Activity' : k.replace(/^P(\d+).*$/, 'Period $1'),
                                    isBreak: false,
                                    defTime: 'Extra'
                                });
                            }
                        });
                    });
                }
            }

            function saveFacultyTtColumns() {
                localStorage.setItem('faculty_tt_cols_' + _getFacultyTTKey(), JSON.stringify(facultyTtColumns));
            }

            window.addFacultyPeriodCol = function () {
                const newIdx = facultyTtColumns.length + 1;
                const newKey = 'P' + newIdx + '_' + Date.now().toString().slice(-4);
                facultyTtColumns.push({
                    key: newKey,
                    label: 'Period ' + newIdx,
                    isBreak: false,
                    defTime: '00.00 - 00.00'
                });
                saveFacultyTtColumns();
                if (window.renderMyTimetable) window.renderMyTimetable();
            };

            window.swapFacultyCol = function (idx, dir) {
                if (idx + dir < 0 || idx + dir >= facultyTtColumns.length) return;
                const temp = facultyTtColumns[idx];
                facultyTtColumns[idx] = facultyTtColumns[idx + dir];
                facultyTtColumns[idx + dir] = temp;
                saveFacultyTtColumns();
                if (window.renderMyTimetable) window.renderMyTimetable();
            };

            window.removeFacultyCol = function (idx) {
                if (confirm('Are you sure you want to remove this period?')) {
                    facultyTtColumns.splice(idx, 1);
                    saveFacultyTtColumns();
                    if (window.renderMyTimetable) window.renderMyTimetable();
                }
            };

            window.updateFacultyColLabel = function (idx, val) {
                facultyTtColumns[idx].label = val;
                saveFacultyTtColumns();
            };

            window.renderMyTimetable = function () {
                const tbody = document.getElementById('myTimetableBody');
                if (!tbody) return;
                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

                let saved = {};
                try { saved = JSON.parse(localStorage.getItem(_getFacultyTTKey()) || '{}'); } catch (e) { }

                loadFacultyTtColumns(typeof saved !== 'undefined' ? saved : null);
                const thead = document.getElementById('myTimetableHead');

                let thHtml = '<tr><th style="width: 90px">Day</th>';
                const headers = saved._headers || {};

                facultyTtColumns.forEach((col, i) => {
                    const timeVal = headers[col.key] || col.defTime;
                    if (col.isBreak && col.key !== 'ACT') {
                        thHtml += `<th class="text-warning position-relative">
                <div class="d-flex justify-content-between px-1 mb-1">
                   ${i > 0 ? `<i class="fa-solid fa-caret-left" style="cursor:pointer" onclick="swapFacultyCol(${i}, -1)"></i>` : `<span></span>`}
                   ${i < facultyTtColumns.length - 1 ? `<i class="fa-solid fa-caret-right" style="cursor:pointer" onclick="swapFacultyCol(${i}, 1)"></i>` : `<span></span>`}
                </div>
                ${col.label}<input type="text" id="myTt${col.key}" class="form-control form-control-sm bg-dark text-white border-secondary text-center text-warning mt-1" style="font-size: 0.75rem; padding: 0.2rem" value="${timeVal}" />
            </th>`;
                    } else {
                        thHtml += `<th class="position-relative">
                <div class="d-flex justify-content-between px-1 text-muted mb-1">
                   ${i > 0 ? `<i class="fa-solid fa-caret-left" style="cursor:pointer" onclick="swapFacultyCol(${i}, -1)"></i>` : `<span></span>`}
                   <i class="fa-solid fa-trash text-danger" style="cursor:pointer" onclick="removeFacultyCol(${i})"></i>
                   ${i < facultyTtColumns.length - 1 ? `<i class="fa-solid fa-caret-right" style="cursor:pointer" onclick="swapFacultyCol(${i}, 1)"></i>` : `<span></span>`}
                </div>
                <input type="text" value="${col.label}" class="form-control form-control-sm bg-transparent border-0 text-white text-center p-0 mb-1" onchange="updateFacultyColLabel(${i}, this.value)" style="font-size: 0.8rem; font-weight: bold;" />
                <input type="text" id="myTt${col.key}" class="form-control form-control-sm bg-dark text-white border-secondary text-center mt-1" style="font-size: 0.75rem; padding: 0.2rem" value="${timeVal}" />
            </th>`;
                    }
                });
                thHtml += '</tr>';

                if (thead) thead.innerHTML = thHtml;

                let html = '';
                days.forEach(day => {
                    const d = saved[day] || {};
                    const esc = v => String(v || '').replace(/"/g, '&quot;');
                    html += `<tr><td class="align-middle text-white fw-bold">${day}</td>`;

                    facultyTtColumns.forEach(col => {
                        if (col.isBreak && col.key !== 'ACT') {
                            html += `<td class="align-middle text-muted small text-center">${col.label.toUpperCase()}</td>`;
                        } else {
                            html += `<td><input type="text" autocomplete="off" id="myTt_${day}_${col.key}" class="form-control form-control-sm bg-dark text-white border-secondary text-center" value="${esc(d[col.key])}" /></td>`;
                        }
                    });
                    html += `</tr>`;
                });
                tbody.innerHTML = html;
            };

            window.renderFacultyPersonalTT = function () {
                const container = document.getElementById('facultyPersonalTTPanel');
                if (!container) return;

                let saved = {};
                try { saved = JSON.parse(localStorage.getItem(_getFacultyTTKey()) || '{}'); } catch (e) { }

                loadFacultyTtColumns(typeof saved !== 'undefined' ? saved : null);

                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                const headers = saved._headers || {};

                const hasData = days.some(d => {
                    const day = saved[d];
                    return day && Object.values(day).some(v => v && v.trim());
                });

                if (!hasData) {
                    container.innerHTML = `
            <div class="text-center py-4 text-muted">
                <i class="fa-solid fa-calendar-xmark fs-2 mb-2 d-block opacity-50"></i>
                <p class="mb-1">No personal timetable saved yet.</p>
                <small>Click <strong class="text-info">YOUR TIMETABLE</strong> in the top bar to feed your schedule.</small>
            </div>`;
                    return;
                }

                let html = `<div class="table-responsive"><table class="table table-dark table-bordered table-sm text-center align-middle mb-0" style="table-layout: fixed;"><thead><tr><th style="width: 90px;">Day</th>`;

                facultyTtColumns.forEach(col => {
                    const timeStr = headers[col.key] || col.defTime;
                    if (col.isBreak && col.key !== 'ACT') {
                        html += `<th class="text-warning">${col.label}<br/><small class="text-muted" style="font-size: 0.75rem;">${timeStr}</small></th>`;
                    } else {
                        html += `<th>${col.label}<br/><small class="text-muted" style="font-size: 0.75rem;">${timeStr}</small></th>`;
                    }
                });
                html += `</tr></thead><tbody>`;

                days.forEach(day => {
                    const d = saved[day] || {};
                    let rowHtml = `<tr><td class="text-white fw-bold">${day}</td>`;

                    facultyTtColumns.forEach(col => {
                        if (col.isBreak && col.key !== 'ACT') {
                            rowHtml += `<td class="text-muted small">${col.label.toUpperCase()}</td>`;
                        } else {
                            const val = d[col.key] || '';
                            if (!val.trim()) {
                                rowHtml += `<td class="text-muted" style="font-size: 0.85rem;">FREE</td>`;
                            } else {
                                const parsedCell = typeof window._parseFacultyCellTokens === 'function'
                                    ? window._parseFacultyCellTokens(val)
                                    : null;
                                if (parsedCell && (parsedCell.classStr || parsedCell.subject || parsedCell.venue)) {
                                    const line1 = parsedCell.classStr || parsedCell.subject || '';
                                    const line2 = parsedCell.classStr ? (parsedCell.subject || '') : '';
                                    const line3 = parsedCell.venue || '';
                                    rowHtml += `<td class="text-info fw-bold" style="font-size: 0.85rem;">${line1}${line2 ? `<br/><small class="text-white fw-normal">${line2}</small>` : ''}${line3 ? `<br/><small class="text-muted">${line3}</small>` : ''}</td>`;
                                } else {
                                    const parts = val.split(',').map(s => s.trim()).filter(Boolean);
                                    if (parts.length >= 3) {
                                        rowHtml += `<td class="text-info fw-bold" style="font-size: 0.85rem;">${parts[1]}<br/><small class="text-white fw-normal">${parts[0]}</small><br/><small class="text-muted">${parts[2]}</small></td>`;
                                    } else if (parts.length === 2) {
                                        if (/^(I|II|III|IV)\s+/i.test(parts[0])) {
                                            rowHtml += `<td class="text-info fw-bold" style="font-size: 0.85rem;">${parts[0]}<br/><small class="text-muted fw-normal">${parts[1]}</small></td>`;
                                        } else {
                                            rowHtml += `<td class="text-info fw-bold" style="font-size: 0.85rem;">${parts[1]}<br/><small class="text-white fw-normal">${parts[0]}</small></td>`;
                                        }
                                    } else {
                                        rowHtml += `<td class="text-info fw-bold" style="font-size: 0.85rem;">${parts[0] || ''}</td>`;
                                    }
                                }
                            }
                        }
                    });
                    rowHtml += `</tr>`;
                    html += rowHtml;
                });

                html += `</tbody></table></div>`;
                container.innerHTML = html;
            };

            window._persistFacultyTimetableWithSync = async function (uname, jsonStr, storageKey) {
                if (uname && localStorage.getItem('jwt_token')) {
                    const res = await apiFetch(`/api/operations/faculty-timetables/${encodeURIComponent(uname)}`, {
                        method: 'POST',
                        body: JSON.stringify({ dataJson: jsonStr })
                    });
                    const rawText = res ? await res.text().catch(() => '') : '';
                    let body = {};
                    try { body = rawText ? JSON.parse(rawText) : {}; } catch (_) { }

                    if (!res || !res.ok) {
                        const errMsg = body.error || body.message || `Failed to save timetable (HTTP ${res ? res.status : 'ERR'}).`;
                        return { ok: false, status: res ? res.status : 0, error: errMsg, conflicts: body.conflicts || [] };
                    }

                    if (storageKey) {
                        localStorage.setItem(storageKey, body.dataJson || jsonStr);
                    }
                    const studentSync = body.studentSync || {};
                    if ((studentSync.entriesUpdated || 0) > 0 || (studentSync.entriesRemoved || 0) > 0) {
                        try {
                            if (Array.isArray(studentSync.affectedSections)) {
                                studentSync.affectedSections.forEach(sec => {
                                    if (sec) localStorage.removeItem(`sece_tt_built_${sec}`);
                                });
                            }
                            if (typeof populateSectionSelects === 'function') populateSectionSelects();
                            if (typeof window.loadTimetableData === 'function') await Promise.resolve(window.loadTimetableData());
                            if (typeof window.invalidateTtSuggestionCatalog === 'function') window.invalidateTtSuggestionCatalog(true);
                        } catch (_) { }
                    }
                    return { ok: true, syncedToDb: true, data: body };
                }

                if (storageKey) {
                    localStorage.setItem(storageKey, jsonStr);
                }
                return { ok: true, syncedToDb: false, data: {} };
            };

            window.saveMyTimetable = async function () {
                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                const data = {};

                loadFacultyTtColumns(typeof saved !== 'undefined' ? saved : null);

                data._headers = {};
                facultyTtColumns.forEach(col => {
                    data._headers[col.key] = (document.getElementById('myTt' + col.key) || {}).value || col.defTime;
                });

                days.forEach(day => {
                    data[day] = {};
                    facultyTtColumns.forEach(col => {
                        if (!col.isBreak || col.key === 'ACT') {
                            const el = document.getElementById(`myTt_${day}_${col.key}`);
                            data[day][col.key] = el ? el.value.trim() : '';
                        }
                    });
                });

                data._columns = facultyTtColumns;

                if (typeof window._findInvalidFacultyCells === 'function') {
                    const invalidCells = window._findInvalidFacultyCells(data, facultyTtColumns);
                    if (invalidCells.length > 0) {
                        const first = invalidCells[0];
                        const warnMsg = `${first.day} ${first.colLabel} ("${first.rawVal}") is missing the Subject name for ${first.classStr || 'that class'}. Please select which subject you handle for that class.`;
                        if (typeof showToast === 'function') showToast('Subject Required', warnMsg, 'warning');
                        alert(warnMsg);
                        const badInput = document.getElementById(`myTt_${first.day}_${first.colKey}`);
                        if (badInput) badInput.focus();
                        return false;
                    }
                }
                if (typeof window._normalizeFacultyGridBeforeSave === 'function') {
                    window._normalizeFacultyGridBeforeSave(data, facultyTtColumns, 'myTt');
                }

                const jsonStr = JSON.stringify(data);
                const uname = String(localStorage.getItem('sece_logged_in_user') || '').toLowerCase();

                let result = { ok: true, syncedToDb: false, data: {} };
                try {
                    result = await window._persistFacultyTimetableWithSync(uname, jsonStr, _getFacultyTTKey());
                } catch (err) {
                    result = { ok: false, error: err.message || 'Network error while saving timetable.' };
                }

                if (!result.ok) {
                    const title = result.status === 409 ? 'Class Period Conflict' : 'Save Failed';
                    if (typeof showToast === 'function') showToast(title, result.error, 'danger');
                    alert(result.error);
                    return false;
                }

                if (typeof bootstrap !== 'undefined') {
                    const modalEl = document.getElementById('myTimetableModal');
                    if (modalEl) {
                        const modal = bootstrap.Modal.getInstance(modalEl);
                        if (modal) modal.hide();
                    }
                }
                const studentSync = (result.data && result.data.studentSync) || {};
                const affected = Array.isArray(studentSync.affectedSections) ? studentSync.affectedSections : [];
                const msg = result.syncedToDb
                    ? (affected.length > 0
                        ? `Timetable saved to database & synced to Student TT: ${affected.join(', ')}.`
                        : 'Your timetable has been saved to database.')
                    : 'Your timetable has been saved.';
                showToast('Success', msg);
                if (window.renderFacultyPersonalTT) window.renderFacultyPersonalTT();
                return Boolean(result.syncedToDb);
            };


            window._downloadTtEnabled = true;

            window.applyDownloadTtVisibility = function (enabled) {
                const isEnabled = enabled !== false;
                window._downloadTtEnabled = isEnabled;
                const isAdminView = (typeof currentUserRole !== 'undefined' && currentUserRole === 'ADMIN') ||
                    String(localStorage.getItem('user_role') || '').toUpperCase() === 'ADMIN' ||
                    window.location.pathname.includes('/admin');

                // Student & Faculty ALWAYS keep Download TT built-in and visible; ONLY Admin view is toggled
                const stuWrap = document.getElementById('studentDownloadTtWrap');
                if (stuWrap) stuWrap.classList.remove('d-none');

                ['sidebarDownloadTtWrap', 'facultyDownloadPngBtn'].forEach(id => {
                    const el = document.getElementById(id);
                    if (el) el.classList.toggle('d-none', isAdminView && !isEnabled);
                });

                const sw = document.getElementById('adminDownloadTtSwitch');
                if (sw) sw.checked = isEnabled;
                const enBtn = document.getElementById('adminEnableDownloadTtBtn');
                const disBtn = document.getElementById('adminDisableDownloadTtBtn');
                if (enBtn) enBtn.disabled = isEnabled;
                if (disBtn) disBtn.disabled = !isEnabled;
                const badge = document.getElementById('adminDownloadTtBadge');
                if (badge) {
                    badge.textContent = isEnabled ? 'Enabled' : 'Disabled';
                    badge.className = `badge ${isEnabled ? 'bg-success' : 'bg-danger'}`;
                }
                const bannerBtn = document.getElementById('adminBannerDownloadTtBtn');
                if (bannerBtn) {
                    bannerBtn.innerHTML = `<i class="fa-solid fa-sliders me-1"></i> Download TT: ${isEnabled ? 'ON' : 'OFF'}`;
                    bannerBtn.className = `btn btn-sm py-0 ${isEnabled ? 'btn-outline-info' : 'btn-outline-danger'}`;
                }
            };

            window.refreshDownloadTtSetting = async function () {
                if (!localStorage.getItem('jwt_token')) return;
                try {
                    const res = await apiFetch('/api/operations/download-tt-setting');
                    if (res && res.ok) {
                        const data = await res.json();
                        window.applyDownloadTtVisibility(data.downloadTtEnabled !== false);
                    }
                } catch (e) { }
            };

            window.toggleDownloadTtEnabled = async function (enabled) {
                if (!adminOnly()) {
                    const sw = document.getElementById('adminDownloadTtSwitch');
                    if (sw) sw.checked = window._downloadTtEnabled !== false;
                    return;
                }
                const target = !!enabled;
                try {
                    const res = await apiFetch('/api/operations/download-tt-setting', {
                        method: 'PUT',
                        body: JSON.stringify({ enabled: target })
                    });
                    const data = await res.json().catch(() => ({}));
                    if (!res || !res.ok) throw new Error(data.error || 'Failed to update Download TT setting.');
                    window.applyDownloadTtVisibility(data.downloadTtEnabled !== false);
                    showToast(
                        data.downloadTtEnabled ? 'Admin Download TT Enabled' : 'Admin Download TT Disabled',
                        data.downloadTtEnabled
                            ? 'Download TT is now enabled in Admin view.'
                            : 'Download TT is now disabled in Admin view (Student & Faculty remain built-in).'
                    );
                } catch (err) {
                    window.applyDownloadTtVisibility(window._downloadTtEnabled);
                    alert('Error updating Download TT setting: ' + err.message);
                }
            };

            function exportTimetableCSV() {
                const isAdminView = (typeof currentUserRole !== 'undefined' && currentUserRole === 'ADMIN') ||
                    window.location.pathname.includes('/admin');
                if (isAdminView && window._downloadTtEnabled === false) {
                    showToast('Download Disabled', 'Admin Download TT option is currently disabled.');
                    return;
                }
                if (currentUserRole === 'FACULTY') {
                    const uname = String(localStorage.getItem('sece_logged_in_user') || 'faculty').toUpperCase();
                    const ttKey = 'faculty_personal_tt_' + uname.toLowerCase();
                    let saved = {};
                    try { saved = JSON.parse(localStorage.getItem(ttKey) || '{}'); } catch (e) { }

                    loadFacultyTtColumns(typeof saved !== 'undefined' ? saved : null);

                    let csv = 'Day';
                    facultyTtColumns.forEach(col => {
                        csv += ',' + col.label.replace(/,/g, '');
                    });
                    csv += '\n';

                    const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

                    days.forEach(day => {
                        const d = saved[day] || {};
                        let row = [day];
                        facultyTtColumns.forEach(col => {
                            if (col.isBreak && col.key !== 'ACT') {
                                row.push('""');
                            } else {
                                row.push(`"${(d[col.key] || '').replace(/"/g, '""')}"`);
                            }
                        });
                        csv += row.join(',') + '\n';
                    });

                    const blob = new Blob([csv], { type: 'text/csv' });
                    const url = window.URL.createObjectURL(blob);
                    const a = document.createElement('a');
                    a.setAttribute('href', url);
                    a.setAttribute('download', `FACULTY_TIMETABLE_${uname}.csv`);
                    document.body.appendChild(a);
                    a.click();
                    document.body.removeChild(a);
                    window.URL.revokeObjectURL(url);
                    showToast('CSV Downloaded!', `Saved FACULTY_TIMETABLE_${uname}.csv spreadsheet.`);
                    return;
                }

                let csv = 'Day,Period 1,Period 2,Period 3,Period 4,Period 5,Period 6,Period 7\n';
                const data = timetableData[currentSection] || timetableData['II CSE C'];
                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

                days.forEach(day => {
                    const periods = data[day] || [];
                    const row = [day, ...periods.map(p => `"${p.sub} (${p.faculty} - ${p.venue})"`)];
                    csv += row.join(',') + '\n';
                });

                const blob = new Blob([csv], { type: 'text/csv' });
                const url = window.URL.createObjectURL(blob);
                const a = document.createElement('a');
                a.setAttribute('href', url);
                a.setAttribute('download', `SECE_Timetable_${currentSection}.csv`);
                document.body.appendChild(a);
                a.click();
                document.body.removeChild(a);
                window.URL.revokeObjectURL(url);
                showToast('CSV Downloaded!', `Saved SECE_Timetable_${currentSection}.csv spreadsheet.`);
            }


            // --- Manage Class Timetable Logic ---

            let mcTtColumns = [];

            function loadMcTtColumns(sectionKey) {
                const defaultCols = [
                    { label: '1', key: 'P1', defTime: '08.40 - 09.40' },
                    { label: '2', key: 'P2', defTime: '09.40 - 10.40' },
                    { label: 'Tea Break', key: 'Tea', isBreak: true, defTime: '10.40 - 11.00' },
                    { label: '3', key: 'P3', defTime: '11.00 - 12.00' },
                    { label: '4', key: 'P4', defTime: '12.00 - 01.00' },
                    { label: 'Lunch Break', key: 'Lunch', isBreak: true, defTime: '01.00 - 01.40' },
                    { label: '5', key: 'P5', defTime: '01.40 - 02.30' },
                    { label: 'Activity', key: 'ACT', isBreak: true, defTime: 'Activity' },
                    { label: '6', key: 'P6', defTime: '02.30 - 03.20' },
                    { label: '7', key: 'P7', defTime: '03.20 - 04.10' }
                ];
                let savedCols = null;
                try {
                    savedCols = JSON.parse(localStorage.getItem('mc_tt_cols_' + sectionKey));
                } catch (e) { }

                if (savedCols && Array.isArray(savedCols) && savedCols.length > 0 && !_isLegacyStaleCollegeSchedule(savedCols)) {
                    mcTtColumns = savedCols;
                } else {
                    mcTtColumns = defaultCols;
                }
            }

            function saveMcTtColumns(sectionKey) {
                localStorage.setItem('mc_tt_cols_' + sectionKey, JSON.stringify(mcTtColumns));
            }

            window.initManageClassTt = function () {
                // Automatically load the default selected class timetable when the modal opens
                document.getElementById('mcTtGridContainer').classList.remove('d-none');
                if (window.loadManageClassTt) {
                    window.loadManageClassTt();
                }
            };

            window.mcSwapCol = function (idx, dir) {
                if (idx + dir < 0 || idx + dir >= mcTtColumns.length) return;
                const temp = mcTtColumns[idx];
                mcTtColumns[idx] = mcTtColumns[idx + dir];
                mcTtColumns[idx + dir] = temp;
                const sectionKey = _getMcSectionKey();
                saveMcTtColumns(sectionKey);
                window.renderManageClassTt(sectionKey);
            };

            window.mcRemoveCol = function (idx) {
                if (confirm('Are you sure you want to remove this period?')) {
                    mcTtColumns.splice(idx, 1);
                    const sectionKey = _getMcSectionKey();
                    saveMcTtColumns(sectionKey);
                    window.renderManageClassTt(sectionKey);
                }
            };

            window.mcUpdateColLabel = function (idx, val) {
                mcTtColumns[idx].label = val;
                const sectionKey = _getMcSectionKey();
                saveMcTtColumns(sectionKey);
            };

            window.mcAddPeriodCol = function () {
                const keyStr = "P" + (new Date().getTime().toString().substring(8));
                mcTtColumns.push({ label: 'New', key: keyStr, defTime: '00.00 - 00.00' });
                const sectionKey = _getMcSectionKey();
                saveMcTtColumns(sectionKey);
                window.renderManageClassTt(sectionKey);
            };

            function _getMcSectionKey() {
                const yr = document.getElementById('mcYearSelect').value;
                const dept = document.getElementById('mcDeptSelect').value;
                const sec = document.getElementById('mcSecSelect').value;
                return `${yr} ${dept} ${sec}`;
            }

            window.loadManageClassTt = function () {
                const sectionKey = _getMcSectionKey();
                document.getElementById('mcTtTitle').innerText = 'Editing: ' + sectionKey;
                document.getElementById('mcTtGridContainer').classList.remove('d-none');
                window.renderManageClassTt(sectionKey);
            };

            window.renderManageClassTt = async function (sectionKey) {
                const tbody = document.getElementById('mcTtBody');
                if (!tbody) return;

                loadMcTtColumns(sectionKey);

                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                let saved = {};
                let hasSavedData = false;
                try {
                    let raw = localStorage.getItem('class_tt_' + sectionKey);
                    if (raw) {
                        saved = JSON.parse(raw);
                        hasSavedData = true;
                    }
                } catch (e) { }

                // If no saved data in localStorage, fetch from backend API
                if (!hasSavedData) {
                    try {
                        const secRes = await fetch('/api/sections', { headers: { 'Authorization': 'Bearer ' + localStorage.getItem('sece_token') } });
                        if (secRes.ok) {
                            const sections = await secRes.json();
                            let q1 = sectionKey.toUpperCase();
                            let q2 = sectionKey.replace(/ /g, '_').toUpperCase();
                            let matchSec = sections.find(s => {
                                let sn = (s.sectionName || '').toUpperCase();
                                return sn === q1 || sn === q2 || sn.includes(q1) || sn.includes(q2);
                            });

                            if (matchSec) {
                                const ttRes = await fetch('/api/timetable/section/' + matchSec.id, { headers: { 'Authorization': 'Bearer ' + localStorage.getItem('sece_token') } });
                                if (ttRes.ok) {
                                    const sectionEntries = await ttRes.json();
                                    days.forEach(day => {
                                        saved[day] = {};
                                        mcTtColumns.forEach(col => { if (!col.isBreak || col.key === 'ACT') saved[day][col.key] = 'FREE'; });
                                    });
                                    sectionEntries.forEach(entry => {
                                        let day = entry.day;
                                        if (saved[day]) {
                                            let slotToKeyMap = { 1: 'P1', 2: 'P2', 3: 'P3', 4: 'P4', 5: 'P5', 6: 'P6', 7: 'P7' };
                                            let colKey = slotToKeyMap[entry.slotNumber];
                                            if (colKey) {
                                                saved[day][colKey] = entry.subjectName || entry.subjectCode || 'FREE';
                                            }
                                        }
                                    });
                                }
                            }
                        }
                    } catch (e) { console.error("Error fetching section timetable", e); }
                }

                const thead = document.getElementById('mcTtHead');
                let thHtml = '<tr><th>Day</th>';
                const headers = saved._headers || {};

                mcTtColumns.forEach((col, i) => {
                    const timeVal = headers[col.key] || col.defTime;
                    if (col.isBreak && col.key !== 'ACT') {
                        thHtml += `<th class="text-warning" style="position: relative;">
                <div style="position:absolute; top:2px; left:2px; right:2px; display:flex; justify-content:space-between; font-size: 0.7rem; opacity: 0.7">
                   ${i > 0 ? `<i class="fa-solid fa-caret-left" style="cursor:pointer" onclick="mcSwapCol(${i}, -1)"></i>` : `<span></span>`}
                   ${i < mcTtColumns.length - 1 ? `<i class="fa-solid fa-caret-right" style="cursor:pointer" onclick="mcSwapCol(${i}, 1)"></i>` : `<span></span>`}
                </div>
                <br/>
                ${col.label.toUpperCase()}
                <br/><input type="text" id="mcTtHeader${col.key}" style="background:transparent; border:none; color:inherit; text-align:center; font-size:0.7rem; width:100%" value="${timeVal}" />
            </th>`;
                    } else {
                        thHtml += `<th style="position: relative;">
                <div style="position:absolute; top:2px; left:2px; right:2px; display:flex; justify-content:space-between; font-size: 0.7rem; opacity: 0.5">
                   ${i > 0 ? `<i class="fa-solid fa-caret-left" style="cursor:pointer" onclick="mcSwapCol(${i}, -1)"></i>` : `<span></span>`}
                   <i class="fa-solid fa-trash text-danger" style="cursor:pointer" onclick="mcRemoveCol(${i})"></i>
                   ${i < mcTtColumns.length - 1 ? `<i class="fa-solid fa-caret-right" style="cursor:pointer" onclick="mcSwapCol(${i}, 1)"></i>` : `<span></span>`}
                </div>
                <input type="text" id="mcTtLabel${col.key}" style="background:transparent; border:none; color:inherit; text-align:center; font-weight:bold; width:100%; margin-top:8px" value="${col.label}" onchange="mcUpdateColLabel(${i}, this.value)" />
                <br/><input type="text" id="mcTtHeader${col.key}" style="background:transparent; border:none; color:var(--bs-gray-500); text-align:center; font-size:0.75rem; width:100%" value="${timeVal}" />
            </th>`;
                    }
                });
                thHtml += '</tr>';
                thead.innerHTML = thHtml;

                let html = '';
                days.forEach(day => {
                    let dayData = saved[day] || {};
                    html += `<tr><td class="fw-bold">${day}</td>`;
                    mcTtColumns.forEach(col => {
                        if (col.isBreak && col.key !== 'ACT') {
                            html += `<td class="text-warning small align-middle">${col.label.toUpperCase()}</td>`;
                        } else {
                            const cellData = dayData[col.key] || 'FREE';
                            let val = typeof cellData === 'object' ? cellData.value : cellData;
                            let type = typeof cellData === 'object' ? cellData.type : 'Permanent';

                            html += `<td style="min-width: 120px; vertical-align: middle;">
                    <input type="text" id="mcTtCell_${day}_${col.key}" style="background:transparent; border:none; outline:none; text-align:center; width:100%; font-weight:700;" class="${val !== 'FREE' ? 'text-info' : 'text-secondary'}" value="${val}" />
                    <div class="mt-1 d-flex justify-content-center">
                        <select id="mcTtType_${day}_${col.key}" style="background:transparent; border:1px solid rgba(255,255,255,0.1); border-radius:3px; outline:none; text-align:center; font-size: 0.65rem;" class="${type === 'Temporary' ? 'text-warning' : 'text-muted'}">
                            <option style="background:#212529" value="Permanent" ${type === 'Permanent' ? 'selected' : ''}>Perm</option>
                            <option style="background:#212529" value="Temporary" ${type === 'Temporary' ? 'selected' : ''}>Temp</option>
                        </select>
                    </div>
                </td>`;
                        }
                    });
                    html += '</tr>';
                });
                tbody.innerHTML = html;
            };

            window.saveManageClassTt = function () {
                const sectionKey = _getMcSectionKey();
                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                let data = { _headers: {} };

                mcTtColumns.forEach(col => {
                    const hInput = document.getElementById(`mcTtHeader${col.key}`);
                    if (hInput) data._headers[col.key] = hInput.value;
                });

                days.forEach(day => {
                    data[day] = {};
                    mcTtColumns.forEach(col => {
                        if (col.isBreak && col.key !== 'ACT') return;
                        const input = document.getElementById(`mcTtCell_${day}_${col.key}`);
                        const typeSel = document.getElementById(`mcTtType_${day}_${col.key}`);
                        if (input) {
                            let v = input.value || 'FREE';
                            let t = typeSel ? typeSel.value : 'Permanent';
                            data[day][col.key] = { value: v, type: t };
                        }
                    });
                });

                localStorage.setItem('class_tt_' + sectionKey, JSON.stringify(data));
                const syncGrid = {};
                days.forEach(d => {
                    syncGrid[d] = {};
                    for (let p = 1; p <= 7; p++) {
                        const cell = data[d] ? data[d]['P' + p] : null;
                        const val = cell && typeof cell === 'object' ? (cell.value || '') : (cell || '');
                        syncGrid[d]['P' + p] = (val && val.toUpperCase() !== 'FREE') ? val : '';
                    }
                });
                _syncSectionTimetableAndRefreshFaculty(sectionKey, syncGrid);
                showToast('Success', 'Class timetable saved successfully!', 'success');
                bootstrap.Modal.getInstance(document.getElementById('manageClassTtModal')).hide();

                if (typeof renderTimetableGrid === 'function') {
                    renderTimetableGrid();
                }
            };


            window.handleChangePasswordSubmit = async function (e) {
                if (e && e.preventDefault) e.preventDefault();
                const currentPassword = document.getElementById('cpCurrentPassword')?.value || '';
                const newPassword = document.getElementById('cpNewPassword')?.value || '';
                const confirmPassword = document.getElementById('cpConfirmPassword')?.value || '';

                if (!currentPassword || !newPassword || !confirmPassword) {
                    alert("Please fill in all password fields.");
                    return;
                }
                if (newPassword !== confirmPassword) {
                    alert("New password and confirmation do not match.");
                    return;
                }
                try {
                    const params = new URLSearchParams({ currentPassword, newPassword });
                    const res = await apiFetch('/api/auth/change-password?' + params.toString(), { method: 'POST' });
                    const data = await res.json().catch(() => ({}));
                    if (res && res.ok) {
                        const modalEl = document.getElementById('changePasswordModal');
                        if (modalEl && typeof bootstrap !== 'undefined') {
                            bootstrap.Modal.getInstance(modalEl)?.hide();
                        }
                        document.getElementById('changePasswordForm')?.reset();
                        showToast('Password Updated', data.message || 'Password updated successfully.');
                    } else {
                        alert(data.message || data.error || 'Failed to change password.');
                    }
                } catch (err) {
                    alert("An error occurred while changing password.");
                }
            };



            window.openFacultyProfileModal = async function () {
                if (currentUserRole !== 'FACULTY') { alert('This profile is available only to Faculty accounts.'); return; }

                const body = document.getElementById('facultyProfileBody');
                if (!body) return;

                let username = localStorage.getItem('sece_logged_in_user');
                try {
                    const userInfo = JSON.parse(localStorage.getItem('user_info'));
                    if (userInfo && userInfo.username) username = userInfo.username;
                } catch (e) { }

                try {
                    body.innerHTML = '<div class="text-center py-2"><div class="spinner-border text-info" role="status"></div></div>';
                    const fetchFn = (typeof apiFetch === 'function') ? apiFetch : fetch;
                    const res = await fetchFn('/api/teachers');
                    if (res.ok) {
                        const facultyList = await res.json();
                        const f = facultyList.find(st => st.user && String(st.user.username).toLowerCase() === String(username).toLowerCase());

                        if (f) {
                            const computedUsername = f.user ? f.user.username : username;
                            const password = getStoredPassword(computedUsername) || 'faculty123';
                            const deptName = f.department ? f.department.name : '-';
                            const collegeEmail = f.collegeEmail || (f.user ? (f.user.email || '-') : '-');

                            body.innerHTML = `
                    <div class="row g-3 small">
                        <div class="col-12 text-center mb-3">
                            <i class="fa-solid fa-user-tie fa-4x text-info mb-2"></i>
                            <h4 class="text-white fw-bold mb-0">${escapeHtml(_getFacultyDisplayName(f))}</h4>
                            <span class="badge bg-secondary mt-1">${escapeHtml(deptName)}</span>
                        </div>
                        <div class="col-12"><hr class="border-secondary my-1"></div>
                        <div class="col-6"><strong>Name:</strong><br>${escapeHtml(_getFacultyDisplayName(f))}</div>
                        <div class="col-6"><strong>Designation:</strong><br>${escapeHtml(f.designation || '-')}</div>
                        <div class="col-6"><strong>Faculty ID:</strong><br>${escapeHtml(f.employeeId || '-')}</div>
                        <div class="col-6"><strong>Department:</strong><br>${escapeHtml(deptName)}</div>
                        <div class="col-12"><strong>College Email:</strong><br>${escapeHtml(collegeEmail)}</div>
                        <div class="col-12"><hr class="border-secondary my-1"></div>
                        <div class="col-6"><strong>Username:</strong><br><code>${escapeHtml(computedUsername)}</code></div>
                        <div class="col-6"><strong>Password:</strong><br><code class="text-warning">${escapeHtml(password)}</code></div>
                    </div>`;
                        } else {
                            body.innerHTML = '<div class="alert alert-warning">Your faculty record could not be found.</div>';
                        }
                    } else {
                        body.innerHTML = '<div class="alert alert-danger">Failed to fetch faculty details.</div>';
                    }
                } catch (e) {
                    console.error('Error fetching faculty profile from backend:', e);
                    body.innerHTML = '<div class="alert alert-danger">Error connecting to server.</div>';
                }

                const modalEl = document.getElementById('facultyProfileModal');
                if (modalEl) {
                    new bootstrap.Modal(modalEl).show();
                }
            };




            window.staffDirectory = staffDirectory;
            window.saveStaffDirectory = saveStaffDirectory;




            function _populateClassMentorOptions() {
                const faculties = (window.classAdvisorFacultyData || []).filter(f => f && f.id != null);
                const selClass = document.getElementById('advisorSelectClass');
                const selFac = document.getElementById('advisorSelectFaculty');
                const selT1 = document.getElementById('advisorSelectTutor1');
                const selT2 = document.getElementById('advisorSelectTutor2');
                if (!selFac) return;

                const selectedClass = String(selClass?.value || '').trim();
                const curAdvisorId = String(selFac.value || '');
                const curT1Id = String(selT1?.value || '');
                const curT2Id = String(selT2?.value || '');

                const buildOptions = (roleKind, excludeIds) => faculties.map(f => {
                    const idStr = String(f.id);
                    const disp = _getFacultyDisplayName(f) !== '-' ? _getFacultyDisplayName(f) : (f.employeeId || idStr);
                    const dept = f.department ? (f.department.code || f.department.name || '-') : (f.dept || '-');
                    const advFor = String(f.classAdvisorFor || '').trim();
                    const tutFor = String(f.tutorFor || '').trim();

                    let disabled = false;
                    let note = dept;
                    if (excludeIds.includes(idStr)) {
                        disabled = true;
                        note = `${dept} - Already selected in another role`;
                    } else if (roleKind === 'ADVISOR' && tutFor) {
                        disabled = true;
                        note = `${dept} - Tutor (${tutFor})`;
                    } else if (roleKind === 'TUTOR' && advFor) {
                        disabled = true;
                        note = `${dept} - Class Advisor (${advFor})`;
                    } else if (roleKind === 'TUTOR' && tutFor && selectedClass && tutFor.toLowerCase() !== selectedClass.toLowerCase()) {
                        disabled = true;
                        note = `${dept} - Tutor (${tutFor})`;
                    } else if (roleKind === 'ADVISOR' && advFor && (!selectedClass || advFor.toLowerCase() !== selectedClass.toLowerCase())) {
                        note = `${dept} - Advisor (${advFor})`;
                    }
                    return `<option value="${escapeHtml(idStr)}"${disabled ? ' disabled' : ''}>${escapeHtml(disp)} (${escapeHtml(note)})</option>`;
                }).join('');

                const advExcludes = [curT1Id, curT2Id].filter(Boolean);
                selFac.innerHTML = '<option value="">-- Choose Class Advisor --</option>' + buildOptions('ADVISOR', advExcludes);
                if (curAdvisorId && Array.from(selFac.options).some(o => o.value === curAdvisorId && !o.disabled)) {
                    selFac.value = curAdvisorId;
                }

                if (selT1) {
                    const t1Excludes = [curAdvisorId, curT2Id].filter(Boolean);
                    selT1.innerHTML = '<option value="">-- None (Optional) --</option>' + buildOptions('TUTOR', t1Excludes);
                    if (curT1Id && Array.from(selT1.options).some(o => o.value === curT1Id && !o.disabled)) {
                        selT1.value = curT1Id;
                    }
                }
                if (selT2) {
                    const t2Excludes = [curAdvisorId, curT1Id].filter(Boolean);
                    selT2.innerHTML = '<option value="">-- None (Optional) --</option>' + buildOptions('TUTOR', t2Excludes);
                    if (curT2Id && Array.from(selT2.options).some(o => o.value === curT2Id && !o.disabled)) {
                        selT2.value = curT2Id;
                    }
                }
            }

            window.onClassMentorSelectChange = function (changedField) {
                const selClass = document.getElementById('advisorSelectClass');
                const selFac = document.getElementById('advisorSelectFaculty');
                const selT1 = document.getElementById('advisorSelectTutor1');
                const selT2 = document.getElementById('advisorSelectTutor2');
                const alertBox = document.getElementById('manageAdvisorAlert');
                if (alertBox) alertBox.classList.add('d-none');

                if (changedField === 'class' && selClass) {
                    const cls = String(selClass.value || '').trim().toLowerCase();
                    const faculties = window.classAdvisorFacultyData || [];
                    const adv = faculties.find(f => String(f.classAdvisorFor || '').trim().toLowerCase() === cls);
                    const tuts = faculties.filter(f => String(f.tutorFor || '').trim().toLowerCase() === cls);
                    if (selFac) selFac.value = adv ? String(adv.id) : '';
                    if (selT1) selT1.value = tuts[0] ? String(tuts[0].id) : '';
                    if (selT2) selT2.value = tuts[1] ? String(tuts[1].id) : '';
                }
                _populateClassMentorOptions();
            };

            window.editClassMentors = function (sectionName) {
                const selClass = document.getElementById('advisorSelectClass');
                if (selClass) {
                    selClass.value = sectionName;
                    window.onClassMentorSelectChange('class');
                    selClass.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
                }
            };

            window.renderManageClassAdvisors = async function () {
                const selFac = document.getElementById('advisorSelectFaculty');
                const selT1 = document.getElementById('advisorSelectTutor1');
                const selT2 = document.getElementById('advisorSelectTutor2');
                const selClass = document.getElementById('advisorSelectClass');
                const tbody = document.getElementById('classAdvisorsTbody');
                const alertBox = document.getElementById('manageAdvisorAlert');
                if (alertBox) alertBox.classList.add('d-none');

                if (selFac) selFac.innerHTML = '<option value="">-- Loading Faculty --</option>';
                if (selT1) selT1.innerHTML = '<option value="">-- Loading Faculty --</option>';
                if (selT2) selT2.innerHTML = '<option value="">-- Loading Faculty --</option>';
                if (selClass) selClass.innerHTML = '<option value="">-- Loading Classes --</option>';
                if (tbody) tbody.innerHTML = '<tr><td colSpan="5" class="text-center text-muted">Loading...</td></tr>';

                try {
                    const fetchFn = (typeof apiFetch === 'function') ? apiFetch : fetch;
                    const [teachersResponse, sectionsResponse] = await Promise.all([
                        fetchFn('/api/teachers'),
                        fetchFn('/api/sections')
                    ]);
                    if (!teachersResponse.ok || !sectionsResponse.ok) {
                        throw new Error('Unable to load faculty or class data from the server.');
                    }

                    const faculties = await teachersResponse.json();
                    const sectionRecords = await sectionsResponse.json();
                    if (!Array.isArray(faculties) || !Array.isArray(sectionRecords)) {
                        throw new Error('The server returned invalid faculty or class data.');
                    }
                    window.classAdvisorFacultyData = faculties;

                    let sections = typeof activeSections !== 'undefined' && Array.isArray(activeSections)
                        ? activeSections.map(section => String(section.name || '').trim()).filter(Boolean)
                        : [];
                    if (sections.length === 0) {
                        sections = sectionRecords.map(section => String(section.sectionName || section.name || '').trim()).filter(Boolean);
                    }
                    // Include any classes currently assigned on teacher records too
                    faculties.forEach(f => {
                        if (f.classAdvisorFor && f.classAdvisorFor.trim()) sections.push(f.classAdvisorFor.trim());
                        if (f.tutorFor && f.tutorFor.trim()) sections.push(f.tutorFor.trim());
                    });
                    sections = [...new Set(sections)].sort();

                    if (selClass) {
                        const prevClass = selClass.value || '';
                        selClass.innerHTML = '<option value="">-- Choose Class --</option>' + sections.map(s =>
                            `<option value="${escapeHtml(s)}">${escapeHtml(s)}</option>`
                        ).join('');
                        if (prevClass && sections.includes(prevClass)) selClass.value = prevClass;
                    }

                    _populateClassMentorOptions();

                    if (tbody) {
                        const byClass = new Map();
                        const ensureCls = (clsName) => {
                            const key = String(clsName || '').trim().toUpperCase();
                            if (!byClass.has(key)) {
                                byClass.set(key, { className: String(clsName || '').trim(), advisor: null, tutors: [] });
                            }
                            return byClass.get(key);
                        };
                        faculties.forEach(f => {
                            if (f.classAdvisorFor && f.classAdvisorFor.trim() !== '') {
                                ensureCls(f.classAdvisorFor).advisor = f;
                            }
                            if (f.tutorFor && f.tutorFor.trim() !== '') {
                                ensureCls(f.tutorFor).tutors.push(f);
                            }
                        });

                        const classRows = Array.from(byClass.values()).sort((a, b) => a.className.localeCompare(b.className));
                        if (classRows.length === 0) {
                            tbody.innerHTML = '<tr><td colSpan="5" class="text-center text-muted">No class advisors or tutors assigned yet.</td></tr>';
                        } else {
                            const renderMentorBadge = (f, removeFnName) => {
                                if (!f) return '<span class="text-muted">-</span>';
                                const disp = _getFacultyDisplayName(f) !== '-' ? _getFacultyDisplayName(f) : (f.employeeId || 'Faculty');
                                return `<div class="d-inline-flex align-items-center gap-1">
                                    <span>${escapeHtml(disp)}</span>
                                    <button type="button" class="btn btn-xs btn-outline-danger py-0 px-1" onclick="window.${removeFnName}(${f.id})" title="Remove">
                                        <i class="fa-solid fa-xmark"></i>
                                    </button>
                                </div>`;
                            };
                            tbody.innerHTML = classRows.map(row => `
                                <tr>
                                    <td><span class="badge bg-success">${escapeHtml(row.className)}</span></td>
                                    <td>${renderMentorBadge(row.advisor, 'removeClassAdvisor')}</td>
                                    <td>${renderMentorBadge(row.tutors[0], 'removeClassTutor')}</td>
                                    <td>${renderMentorBadge(row.tutors[1], 'removeClassTutor')}</td>
                                    <td class="text-center">
                                        <button type="button" class="btn btn-sm btn-outline-warning py-0 px-2" onclick="window.editClassMentors('${escapeHtml(row.className)}')" title="Edit Class Advisor & Tutors">
                                            <i class="fa-solid fa-pen"></i> Edit
                                        </button>
                                    </td>
                                </tr>
                            `).join('');
                        }
                    }
                } catch (error) {
                    console.error('Error loading class advisors:', error);
                    if (selFac) selFac.innerHTML = '<option value="">-- Faculty could not be loaded --</option>';
                    if (selT1) selT1.innerHTML = '<option value="">-- Faculty could not be loaded --</option>';
                    if (selT2) selT2.innerHTML = '<option value="">-- Faculty could not be loaded --</option>';
                    if (selClass) selClass.innerHTML = '<option value="">-- Classes could not be loaded --</option>';
                    if (tbody) tbody.innerHTML = '<tr><td colSpan="5" class="text-center text-danger">Could not load class advisors & tutors. Please try again.</td></tr>';
                }
            };

            function _getValidAdminToken() {
                const raw = (localStorage.getItem('jwt_token') || '').trim();
                if (!raw || raw === 'null' || raw === 'undefined') {
                    return { ok: false, reason: 'This session cannot save changes. Sign out and sign in again with the administrator account while the backend is available.' };
                }
                try {
                    const parts = raw.split('.');
                    if (parts.length === 3) {
                        const b64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
                        const payload = JSON.parse(atob(b64));
                        if (payload && payload.exp && Date.now() >= payload.exp * 1000) {
                            return { ok: false, reason: 'Your admin login session expired. Please sign out and sign in again as Admin.' };
                        }
                        if (payload && payload.role && String(payload.role).toUpperCase() !== 'ROLE_ADMIN') {
                            return { ok: false, reason: `Signed-in session has role ${payload.role} instead of ROLE_ADMIN. Please sign out and sign in with the Admin account.` };
                        }
                    }
                } catch (_) { /* ignore decode issues and let backend validate */ }
                return { ok: true, token: raw };
            }

            window.assignClassAdvisor = async function () {
                const selFac = document.getElementById('advisorSelectFaculty');
                const selT1 = document.getElementById('advisorSelectTutor1');
                const selT2 = document.getElementById('advisorSelectTutor2');
                const selClass = document.getElementById('advisorSelectClass');
                const alertBox = document.getElementById('manageAdvisorAlert');

                const showAdvisorErr = (msg) => {
                    if (alertBox) {
                        alertBox.classList.remove('d-none', 'alert-success');
                        alertBox.classList.add('alert-danger');
                        alertBox.innerText = msg;
                    } else {
                        alert(msg);
                    }
                };
                if (alertBox) alertBox.classList.add('d-none');

                const facultyId = String(selFac?.value || '').trim();
                const tutor1Id = String(selT1?.value || '').trim();
                const tutor2Id = String(selT2?.value || '').trim();
                const className = String(selClass?.value || '').trim();

                if (!className || !facultyId) {
                    showAdvisorErr('Please select both Class / Section and Class Advisor.');
                    return;
                }
                if (facultyId === tutor1Id || facultyId === tutor2Id) {
                    showAdvisorErr('Same faculty cannot be assigned as both Class Advisor and Tutor.');
                    return;
                }
                if (tutor1Id && tutor1Id === tutor2Id) {
                    showAdvisorErr('Tutor 1 and Tutor 2 must be different faculty members.');
                    return;
                }

                const faculties = window.classAdvisorFacultyData || [];
                const faculty = faculties.find(item => String(item.id) === facultyId);
                if (!faculty) {
                    showAdvisorErr('Select a faculty member from the server list and try again.');
                    return;
                }
                if (faculty.tutorFor && faculty.tutorFor.trim() !== '') {
                    showAdvisorErr(`${_getFacultyDisplayName(faculty)} is already assigned as Tutor (${faculty.tutorFor}) and cannot be both Class Advisor and Tutor.`);
                    return;
                }
                for (const tId of [tutor1Id, tutor2Id].filter(Boolean)) {
                    const tut = faculties.find(item => String(item.id) === tId);
                    if (tut && tut.classAdvisorFor && tut.classAdvisorFor.trim() !== '') {
                        showAdvisorErr(`${_getFacultyDisplayName(tut)} is already Class Advisor (${tut.classAdvisorFor}) and cannot be both Class Advisor and Tutor.`);
                        return;
                    }
                    if (tut && tut.tutorFor && tut.tutorFor.trim() !== '' && tut.tutorFor.trim().toLowerCase() !== className.toLowerCase()) {
                        showAdvisorErr(`${_getFacultyDisplayName(tut)} is already assigned as Tutor for ${tut.tutorFor}.`);
                        return;
                    }
                }

                const authCheck = _getValidAdminToken();
                if (!authCheck.ok) {
                    showToast('Admin sign-in required', authCheck.reason, 'error');
                    showAdvisorErr(authCheck.reason);
                    return;
                }

                const existing = faculties.find(item =>
                    item.classAdvisorFor && item.classAdvisorFor.toLowerCase() === className.toLowerCase()
                    && String(item.id) !== facultyId);
                if (existing && !confirm(`Class ${className} currently has Class Advisor ${_getFacultyDisplayName(existing)}. Update assignment?`)) {
                    return;
                }

                try {
                    const fetchFn = (typeof apiFetch === 'function') ? apiFetch : fetch;
                    const response = await fetchFn('/api/teachers/class-mentors', {
                        method: 'PUT',
                        headers: {
                            'Content-Type': 'application/json',
                            'Authorization': 'Bearer ' + authCheck.token
                        },
                        body: JSON.stringify({
                            sectionName: className,
                            advisorId: facultyId,
                            tutor1Id: tutor1Id || null,
                            tutor2Id: tutor2Id || null
                        })
                    });
                    if (!response.ok) {
                        let msg = `Request failed (${response.status}).`;
                        try {
                            const errJson = await response.json();
                            if (errJson && errJson.error) msg = errJson.error;
                        } catch (_) {
                            const detail = await response.text().catch(() => '');
                            if (detail) msg = detail;
                        }
                        if (response.status === 401 || response.status === 403) {
                            msg = msg || 'Admin access was denied. Sign out and sign in again with an authenticated administrator account.';
                        }
                        throw new Error(msg);
                    }

                    await window.renderManageClassAdvisors();
                    if (typeof syncStaffDirectoryFromBackend === 'function') {
                        syncStaffDirectoryFromBackend().catch(() => {});
                    }
                    if (alertBox) {
                        alertBox.classList.remove('d-none', 'alert-danger');
                        alertBox.classList.add('alert-success');
                        alertBox.innerText = `Saved Class Advisor & Tutors for ${className}.`;
                    }
                    showToast('Assigned', `${_getFacultyDisplayName(faculty)} assigned as Class Advisor for ${className}.`);

                    const credentialsModal = document.getElementById('viewCredentialsModal');
                    if (window.renderCredentialsList && credentialsModal?.classList.contains('show')) {
                        window.renderCredentialsList();
                    }
                } catch (error) {
                    console.error('Error assigning class advisor:', error);
                    showAdvisorErr(error.message || 'Could not save this class advisor & tutor assignment.');
                    showToast('Assignment failed', error.message || 'Could not save this class advisor assignment.', 'error');
                }
            };

            window.removeClassAdvisor = async function (facultyId) {
                if (!confirm('Are you sure you want to remove this Class Advisor?')) return;
                const faculty = (window.classAdvisorFacultyData || []).find(item => String(item.id) === String(facultyId));
                try {
                    const authCheck = _getValidAdminToken();
                    if (!authCheck.ok) {
                        throw new Error(authCheck.reason);
                    }
                    const fetchFn = (typeof apiFetch === 'function') ? apiFetch : fetch;
                    const response = await fetchFn(`/api/teachers/${encodeURIComponent(facultyId)}/class-advisor`, {
                        method: 'DELETE',
                        headers: {
                            'Authorization': 'Bearer ' + authCheck.token
                        }
                    });
                    if (!response.ok) {
                        const detail = await response.text().catch(() => '');
                        if (response.status === 401 || response.status === 403) {
                            throw new Error(detail || 'Admin access was denied. Sign out and sign in again with an authenticated administrator account.');
                        }
                        throw new Error(detail || `Request failed (${response.status}).`);
                    }

                    await window.renderManageClassAdvisors();
                    showToast('Removed', `Class Advisor role removed for ${faculty ? _getFacultyDisplayName(faculty) : 'faculty member'}.`);

                    const credentialsModal = document.getElementById('viewCredentialsModal');
                    if (window.renderCredentialsList && credentialsModal?.classList.contains('show')) {
                        window.renderCredentialsList();
                    }
                } catch (error) {
                    console.error('Error removing class advisor:', error);
                    showToast('Removal failed', error.message || 'Could not remove this class advisor.', 'error');
                }
            };

            window.removeClassTutor = async function (facultyId) {
                if (!confirm('Are you sure you want to remove this Class Tutor?')) return;
                const faculty = (window.classAdvisorFacultyData || []).find(item => String(item.id) === String(facultyId));
                try {
                    const authCheck = _getValidAdminToken();
                    if (!authCheck.ok) {
                        throw new Error(authCheck.reason);
                    }
                    const fetchFn = (typeof apiFetch === 'function') ? apiFetch : fetch;
                    const response = await fetchFn(`/api/teachers/${encodeURIComponent(facultyId)}/tutor`, {
                        method: 'DELETE',
                        headers: {
                            'Authorization': 'Bearer ' + authCheck.token
                        }
                    });
                    if (!response.ok) {
                        const detail = await response.text().catch(() => '');
                        throw new Error(detail || `Request failed (${response.status}).`);
                    }
                    await window.renderManageClassAdvisors();
                    showToast('Removed', `Tutor role removed for ${faculty ? _getFacultyDisplayName(faculty) : 'faculty member'}.`);
                } catch (error) {
                    console.error('Error removing tutor:', error);
                    showToast('Removal failed', error.message || 'Could not remove this class tutor.', 'error');
                }
            };

            // =========================
            // ACADEMIC YEAR & EXCEL IMPORT HANDLERS
            // =========================
            window.openEditAyModal = function () {
                const ayInput = document.getElementById('ayStartYearInput');
                const saved = localStorage.getItem('sece_global_custom_ay') || '2026 - 2027';
                if (ayInput) {
                    const m = saved.match(/^(\d{4})/);
                    if (m) ayInput.value = m[1];
                }
                const modalEl = document.getElementById('editAyModal');
                if (modalEl) new bootstrap.Modal(modalEl).show();
            };

            window.saveAcademicYear = function () {
                const ayInput = document.getElementById('ayStartYearInput');
                const startYear = ayInput ? parseInt(ayInput.value, 10) : 2026;
                if (isNaN(startYear) || startYear < 2000 || startYear > 3000) {
                    alert('Please enter a valid academic start year.');
                    return;
                }
                const ayText = `${startYear} - ${startYear + 1}`;
                localStorage.setItem('sece_global_custom_ay', ayText);

                const ayHeader = document.getElementById('ayTextHeader');
                if (ayHeader) {
                    if (ayHeader.tagName === 'INPUT') ayHeader.value = ayText;
                    else ayHeader.innerText = ayText;
                }
                const ayStudents = document.getElementById('ayTextHeaderStudents');
                if (ayStudents) ayStudents.innerText = ayText;

                const modalEl = document.getElementById('editAyModal');
                const modal = modalEl ? bootstrap.Modal.getInstance(modalEl) : null;
                if (modal) modal.hide();
                showToast('Academic Year Updated', `Academic year set to ${ayText}.`);
            };

            function _readExcelTable(file) {
                return new Promise((resolve, reject) => {
                    if (typeof XLSX === 'undefined') {
                        reject(new Error('Excel parser library (XLSX) is not loaded.'));
                        return;
                    }
                    const reader = new FileReader();
                    reader.onload = (ev) => {
                        try {
                            const wb = XLSX.read(new Uint8Array(ev.target.result), { type: 'array' });
                            const sheetName = wb.SheetNames[0];
                            if (!sheetName) { resolve({ rows: [], matrix: [] }); return; }
                            const sheet = wb.Sheets[sheetName];
                            const rawRows = XLSX.utils.sheet_to_json(sheet, { defval: '', raw: false });
                            const rows = rawRows.map(obj => {
                                const cleaned = {};
                                Object.entries(obj || {}).forEach(([k, v]) => {
                                    const cleanKey = String(k || '').replace(/^\uFEFF/, '').trim();
                                    cleaned[cleanKey] = String(v ?? '').trim();
                                });
                                return cleaned;
                            }).filter(obj => Object.values(obj).some(v => v !== ''));
                            const matrix = XLSX.utils.sheet_to_json(sheet, { header: 1, defval: '', raw: false })
                                .map(r => (Array.isArray(r) ? r.map(c => String(c ?? '').replace(/^\uFEFF/, '').trim()) : []))
                                .filter(r => r.some(c => c !== ''));
                            resolve({ rows, matrix });
                        } catch (err) {
                            reject(err);
                        }
                    };
                    reader.onerror = () => reject(new Error('Failed to read selected file.'));
                    reader.readAsArrayBuffer(file);
                });
            }

            async function _readExcelRows(file) {
                const { rows } = await _readExcelTable(file);
                return rows;
            }

            function _normColKey(k) {
                return String(k || '').replace(/[\uFEFF*_:\s-]+/g, '').toLowerCase();
            }

            function _pickCol(row, keys) {
                const entries = Object.entries(row || {});
                for (const key of keys) {
                    const target = _normColKey(key);
                    const found = entries.find(([k]) => _normColKey(k) === target);
                    if (found && String(found[1] ?? '').trim() !== '') return String(found[1]).trim();
                }
                return '';
            }

            function _splitFullName(rawFirst, rawLast) {
                const first = String(rawFirst || '').trim();
                const last = String(rawLast || '').trim();
                if (last) return { firstName: first, lastName: last };
                const parts = first.split(/\s+/).filter(Boolean);
                if (parts.length >= 2) {
                    return { firstName: parts.slice(0, -1).join(' '), lastName: parts[parts.length - 1] };
                }
                return { firstName: first, lastName: '.' };
            }

            function _normalizeExcelDay(rawDay) {
                const k = String(rawDay || '').trim().toLowerCase();
                if (!k) return '';
                if (k.startsWith('mon')) return 'Monday';
                if (k.startsWith('tue')) return 'Tuesday';
                if (k.startsWith('wed')) return 'Wednesday';
                if (k.startsWith('thu')) return 'Thursday';
                if (k.startsWith('fri')) return 'Friday';
                if (k.startsWith('sat')) return 'Saturday';
                return '';
            }

            function _isSupportedExcelUpload(file) {
                if (!file) return false;
                return /\.(xlsx|xls|csv)$/i.test(String(file.name || '').trim());
            }

            function _getExcelHeadersNorm(rows, matrix) {
                const rawHeaders = (rows && rows.length > 0 && rows[0])
                    ? Object.keys(rows[0])
                    : ((matrix && matrix.length > 0 && Array.isArray(matrix[0])) ? matrix[0] : []);
                return rawHeaders.map(h => _normColKey(h)).filter(Boolean);
            }

            function _hasHeaderKey(headerSet, keys) {
                return keys.some(k => headerSet.has(_normColKey(k)));
            }

            function _detectSpreadsheetDomain(headerSet, matrix) {
                if (_hasHeaderKey(headerSet, ['Employee ID', 'Faculty ID', 'Emp ID', 'Designation', 'Subject Handling', 'Faculty Name', 'Mobile Number 1', 'Mobile 1', 'phone1'])) {
                    return 'Faculty';
                }
                if (_hasHeaderKey(headerSet, ['Register Number', 'Reg No', 'Roll No', 'Register No', 'RegNum', 'Student Name', 'Parent 1 Mobile', 'Parent Phone 1', 'Parent Mobile 1', 'Resident Type', 'Hostel Block'])) {
                    return 'Student';
                }
                if (_hasHeaderKey(headerSet, ['Subject Code', 'Course Code', 'Subject Title', 'Subject Name', 'Short Name', 'Faculty Incharge', 'Handling Faculty'])) {
                    return 'Subject';
                }
                if (_hasHeaderKey(headerSet, ['Venue Name', 'Venue Type', 'Lab Name', 'Classroom', 'Capacity', 'Seats'])) {
                    return 'Venue';
                }
                const hasDayHdr = _hasHeaderKey(headerSet, ['Day', 'Day Order', 'Weekday']);
                const hasPeriodHdr = Array.from(headerSet).some(h => /^(period[1-7]|p[1-7]|[1-7]|act|activity)($|\/|\.)/.test(h) || /^[1-7]\s*\/?\s*\d{2}/.test(h));
                if (hasDayHdr && hasPeriodHdr) {
                    return 'Timetable';
                }
                if (_hasHeaderKey(headerSet, ['First Name', 'Last Name', 'Personal Email', 'College Email', 'Official Email'])) {
                    return 'Faculty / Student';
                }
                if (_hasHeaderKey(headerSet, ['Venue', 'Room', 'Room Number', 'Block', 'Building'])) {
                    return 'Venue';
                }
                if (Array.isArray(matrix) && matrix.length >= 2) {
                    const dayRows = matrix.slice(0, 8).filter(r => r && _normalizeExcelDay(r[0]));
                    if (dayRows.length >= 2 && hasPeriodHdr) return 'Timetable';
                }
                return null;
            }

            function _validateExcelUploadSchema(expectedType, file, rows, matrix) {
                if (!_isSupportedExcelUpload(file)) {
                    throw new Error('Invalid file uploaded. Please upload a valid Excel (.xlsx, .xls) or CSV (.csv) file.');
                }
                if (!Array.isArray(matrix) || matrix.length === 0) {
                    throw new Error('The imported file is empty.');
                }

                const headersNorm = _getExcelHeadersNorm(rows, matrix);
                const headerSet = new Set(headersNorm);
                const hasPeriodHdr = headersNorm.some(h => /^(period[1-7]|p[1-7]|[1-7]|act|activity)($|\/|\.)/.test(h) || /^[1-7]\s*\/?\s*\d{2}/.test(h));
                const detected = _detectSpreadsheetDomain(headerSet, matrix);

                const schemaConfigs = {
                    VENUE: {
                        label: 'Venues',
                        expectedHint: 'Venue Name, Type, Block, Capacity',
                        forbidden: ['Employee ID', 'Faculty ID', 'Emp ID', 'Designation', 'Faculty Name', 'First Name', 'Last Name', 'Personal Email', 'College Email', 'Official Email', 'Mobile Number', 'Mobile Number 1', 'Mobile 1', 'Phone', 'Phone 1', 'Subject Handling', 'Register Number', 'Reg No', 'Roll Number', 'Roll No', 'Register No', 'RegNum', 'Student Name', 'Parent 1 Mobile', 'Parent Phone 1', 'Parent Mobile 1', 'Resident Type', 'Hostel Block', 'Subject Code', 'Course Code', 'Subject Name', 'Subject Title', 'Short Name', 'Faculty Incharge', 'Day', 'Day Order', 'Weekday', 'Period 1', 'P1'],
                        isValid: () => {
                            const hasDirectVenue = _hasHeaderKey(headerSet, ['Venue Name', 'Venue', 'Room', 'Room Number', 'Lab Name', 'Classroom']);
                            const hasNameAndMeta = headerSet.has('name') && _hasHeaderKey(headerSet, ['Type', 'Venue Type', 'Block', 'Building', 'Capacity', 'Seats']);
                            if (!hasDirectVenue && !hasNameAndMeta) return false;
                            if (Array.isArray(rows) && rows.some(r => {
                                const cap = _pickCol(r, ['Capacity', 'Seats']);
                                const blk = _pickCol(r, ['Block', 'Building']);
                                const typ = _pickCol(r, ['Type', 'Venue Type', 'Category']);
                                const vn = _pickCol(r, ['Venue Name', 'Venue', 'Room', 'Room Number', 'Lab Name', 'Classroom', 'Name']);
                                return /@/.test(cap) || /@/.test(blk) || /@/.test(typ) || /@/.test(vn);
                            })) {
                                return false;
                            }
                            return true;
                        }
                    },
                    SUBJECT: {
                        label: 'Subjects',
                        expectedHint: 'Subject Code, Subject Name, Faculty Incharge, Venue',
                        forbidden: ['Employee ID', 'Faculty ID', 'Emp ID', 'Designation', 'Faculty Name', 'First Name', 'Last Name', 'Personal Email', 'College Email', 'Official Email', 'Mobile Number', 'Mobile Number 1', 'Mobile 1', 'Subject Handling', 'Register Number', 'Reg No', 'Roll Number', 'Roll No', 'Register No', 'RegNum', 'Student Name', 'Parent 1 Mobile', 'Parent Phone 1', 'Parent Mobile 1', 'Resident Type', 'Hostel Block', 'Venue Name', 'Venue Type', 'Block', 'Capacity', 'Seats', 'Day', 'Day Order', 'Weekday', 'Period 1', 'P1'],
                        isValid: () => {
                            const hasCode = _hasHeaderKey(headerSet, ['Subject Code', 'Course Code', 'Code']);
                            const hasTitle = _hasHeaderKey(headerSet, ['Subject Name', 'Subject Title', 'Title', 'Short Name', 'Name']);
                            return hasCode && hasTitle;
                        }
                    },
                    STUDENT: {
                        label: 'Students',
                        expectedHint: 'Register Number, Roll Number, Name, Department, Class, Section',
                        forbidden: ['Employee ID', 'Faculty ID', 'Emp ID', 'Designation', 'Staff ID', 'Faculty Name', 'Subject Handling', 'Mobile Number 1', 'Mobile Number 2', 'Mobile 1', 'Mobile 2', 'Venue Name', 'Venue Type', 'Capacity', 'Seats', 'Subject Code', 'Course Code', 'Subject Name', 'Subject Title', 'Short Name', 'Faculty Incharge', 'Day', 'Day Order', 'Weekday', 'Period 1', 'P1'],
                        isValid: () => {
                            const hasReg = _hasHeaderKey(headerSet, ['Register Number', 'Reg No', 'Roll No', 'Register No', 'RegNum']);
                            const hasName = _hasHeaderKey(headerSet, ['First Name', 'Student Name', 'Full Name', 'Name']);
                            return hasReg && hasName;
                        }
                    },
                    FACULTY: {
                        label: 'Faculty',
                        expectedHint: 'Faculty ID, Name, Designation, College Email, Department, Subject Handling',
                        forbidden: ['Register Number', 'Reg No', 'Roll Number', 'Roll No', 'Register No', 'RegNum', 'Register No / Username', 'Reg No / Username', 'Username', 'Student Name', 'Student ID', 'Admission No', 'USN', 'Parent 1 Mobile', 'Parent 2 Mobile', 'Parent Phone 1', 'Parent Phone 2', 'Parent Mobile 1', 'Parent Mobile 2', 'Parent Phone', 'Parent Mobile', 'Resident Type', 'Resident', 'Hostel Block', 'Room Number', 'Room No', 'Class', 'Section', 'Sec', 'Section / Dept', 'Semester', 'Sem', 'Batch', 'Year', 'Venue Name', 'Venue Type', 'Block', 'Capacity', 'Seats', 'Subject Code', 'Course Code', 'Subject Name', 'Subject Title', 'Short Name', 'Faculty Incharge', 'Day', 'Day Order', 'Weekday', 'Period 1', 'P1'],
                        isValid: () => {
                            const hasIdentity = _hasHeaderKey(headerSet, ['Faculty ID', 'Employee ID', 'Emp ID', 'Faculty Name', 'First Name', 'Full Name', 'Name']);
                            const hasFacultyDetail = _hasHeaderKey(headerSet, ['Faculty ID', 'Employee ID', 'Emp ID', 'Designation', 'Last Name', 'College Email', 'Official Email', 'Email', 'Mobile Number 1', 'Mobile 1', 'Mobile Number', 'Phone 1', 'Phone', 'Subject Handling', 'Department', 'Dept']);
                            return hasIdentity && hasFacultyDetail;
                        }
                    },
                    TIMETABLE: {
                        label: 'Timetable',
                        expectedHint: 'Day, Period 1..Period 7 (or P1..P7)',
                        forbidden: ['Employee ID', 'Faculty ID', 'Emp ID', 'Designation', 'Faculty Name', 'Personal Email', 'College Email', 'Official Email', 'Mobile Number 1', 'Subject Handling', 'Register Number', 'Reg No', 'Roll Number', 'Roll No', 'Register No', 'RegNum', 'Student Name', 'Parent 1 Mobile', 'Parent Phone 1', 'Resident Type', 'Venue Name', 'Venue Type', 'Capacity', 'Seats', 'Subject Code', 'Course Code', 'Subject Title', 'Subject Name'],
                        isValid: () => {
                            const hasDay = _hasHeaderKey(headerSet, ['Day', 'Day Order', 'Weekday'])
                                || (Array.isArray(matrix) && matrix.slice(0, 8).filter(r => r && _normalizeExcelDay(r[0])).length >= 2);
                            const validDayRows = Array.isArray(matrix) ? matrix.filter(r => r && _normalizeExcelDay(r[0])).length : 0;
                            return hasDay && hasPeriodHdr && validDayRows >= 1;
                        }
                    }
                };

                const cfg = schemaConfigs[expectedType];
                if (!cfg) return;

                if (_hasHeaderKey(headerSet, cfg.forbidden) || !cfg.isValid()) {
                    const detectedNote = (detected && detected.toUpperCase() !== expectedType)
                        ? ` Uploaded file looks like a ${detected} sheet.`
                        : '';
                    throw new Error(`Invalid file uploaded for ${cfg.label}. Please upload a valid ${cfg.label} Excel/CSV file (expected: ${cfg.expectedHint}).${detectedNote}`);
                }
            }

            window._exportRowsToExcel = function (headers, rows, sheetName, filePrefix, emptyLabel) {
                if (typeof XLSX !== 'undefined' && XLSX.utils && XLSX.writeFile) {
                    const ws = rows.length > 0
                        ? XLSX.utils.json_to_sheet(rows, { header: headers })
                        : XLSX.utils.aoa_to_sheet([headers]);
                    ws['!cols'] = headers.map(h => ({ wch: Math.max(h.length + 4, 16) }));
                    const wb = XLSX.utils.book_new();
                    XLSX.utils.book_append_sheet(wb, ws, sheetName || 'Sheet1');
                    XLSX.writeFile(wb, `${filePrefix}.xlsx`);
                } else {
                    const escCsv = v => `"${String(v ?? '').replace(/"/g, '""')}"`;
                    const csvLines = [
                        headers.map(escCsv).join(','),
                        ...rows.map(r => headers.map(h => escCsv(r[h])).join(','))
                    ];
                    const blob = new Blob(['\uFEFF' + csvLines.join('\r\n')], { type: 'text/csv;charset=utf-8;' });
                    const url = URL.createObjectURL(blob);
                    const a = document.createElement('a');
                    a.href = url;
                    a.download = `${filePrefix}.csv`;
                    document.body.appendChild(a);
                    a.click();
                    document.body.removeChild(a);
                    URL.revokeObjectURL(url);
                }

                if (typeof showToast === 'function') {
                    const label = emptyLabel || 'record(s)';
                    showToast(
                        'Excel Downloaded',
                        rows.length > 0
                            ? `Downloaded ${rows.length} ${label} to ${filePrefix}.xlsx.`
                            : `Downloaded template (${filePrefix}.xlsx).`,
                        'success'
                    );
                }
            };

            window.downloadStudentExcel = async function () {
                try {
                    let students = [];
                    if (typeof apiFetch === 'function' && localStorage.getItem('jwt_token')) {
                        const res = await apiFetch('/api/students');
                        if (res && res.ok) {
                            const apiList = await res.json().catch(() => []);
                            if (Array.isArray(apiList) && apiList.length > 0) students = apiList;
                        }
                    }
                    if (!students.length && Array.isArray(window.studentsRoster) && window.studentsRoster.length > 0) {
                        students = window.studentsRoster;
                    }

                    const formatMeta = typeof window.formatStudentRecordForDisplay === 'function'
                        ? window.formatStudentRecordForDisplay
                        : (s) => ({
                            deptDisplay: s.department ? (s.department.code || s.department.name || '') : '',
                            classDisplay: s.course ? (s.course.code || s.course.name || '') : '',
                            secDisplay: s.section ? (s.section.sectionName || '') : (s.sec || ''),
                            semDisplay: s.semester || ''
                        });

                    const headers = [
                        'Name', 'Roll Number', 'Register Number',
                        'Personal Email', 'College Email', 'Mobile Number',
                        'Parent 1 Mobile', 'Parent 2 Mobile', 'Resident Type',
                        'Hostel Block', 'Room Number', 'Department',
                        'Class', 'Section', 'Semester'
                    ];

                    const rows = students.map(s => {
                        const meta = formatMeta(s);
                        const fullName = _getStudentDisplayName(s);
                        const fullSec = s.section && s.section.sectionName ? s.section.sectionName : (s.sec || meta.secDisplay || '');
                        return {
                            'Name': fullName === '-' ? '' : fullName,
                            'Roll Number': s.rollNumber || '',
                            'Register Number': s.registerNumber || s.roll || '',
                            'Personal Email': s.email || s.personalEmail || '',
                            'College Email': s.collegeEmail || '',
                            'Mobile Number': s.phone || '',
                            'Parent 1 Mobile': s.parentPhone1 || '',
                            'Parent 2 Mobile': s.parentPhone2 || '',
                            'Resident Type': s.residentType || 'Day Scholar',
                            'Hostel Block': s.hostelBlock || '',
                            'Room Number': s.roomNumber || '',
                            'Department': (meta.deptDisplay && meta.deptDisplay !== '-') ? meta.deptDisplay : '',
                            'Class': (meta.classDisplay && meta.classDisplay !== '-') ? meta.classDisplay : '',
                            'Section': (fullSec && fullSec !== '-') ? fullSec : '',
                            'Semester': (meta.semDisplay && meta.semDisplay !== '-') ? meta.semDisplay : (s.semester || '')
                        };
                    });

                    window._exportRowsToExcel(headers, rows, 'Students', 'students_list', 'student record(s)');
                } catch (err) {
                    console.error('Error exporting students Excel:', err);
                    alert('Failed to download student Excel file: ' + (err.message || err));
                }
            };

            window.importStudentExcel = async function (event) {
                const file = event.target.files?.[0];
                if (!file) return;
                try {
                    if (!_isSupportedExcelUpload(file)) {
                        throw new Error('Invalid file uploaded for Students. Please select a valid .xlsx, .xls, or .csv file.');
                    }
                    const { rows, matrix } = await _readExcelTable(file);
                    _validateExcelUploadSchema('STUDENT', file, rows, matrix);
                    if (!rows.length) { alert('The selected file contains no student rows.'); return; }

                    const existingByReg = new Map();
                    const existingEmails = new Set();
                    const existRes = await apiFetch('/api/students').catch(() => null);
                    if (existRes && existRes.ok) {
                        const existList = await existRes.json().catch(() => []);
                        (Array.isArray(existList) ? existList : []).forEach(s => {
                            const key = String(s.registerNumber || '').trim().toUpperCase();
                            if (key) existingByReg.set(key, s);
                            if (s.email) existingEmails.add(String(s.email).trim().toLowerCase());
                            if (s.collegeEmail) existingEmails.add(String(s.collegeEmail).trim().toLowerCase());
                        });
                    }

                    const seenRegInFile = new Set();
                    const seenEmailInFile = new Set();
                    let added = 0, duplicateInFile = 0, alreadyExists = 0, failed = 0;
                    const reasons = [];
                    for (let idx = 0; idx < rows.length; idx++) {
                        const r = rows[idx];
                        const regNo = _pickCol(r, ['Register Number', 'Reg No', 'Register No', 'RegNum', 'registerNumber', 'Roll No']);
                        const rawName = _pickCol(r, ['Name', 'Student Name', 'Full Name', 'First Name', 'firstName']);
                        const rawLast = _pickCol(r, ['Last Name', 'lastName']);
                        const rollNumber = _pickCol(r, ['Roll Number', 'Roll No', 'rollNumber']);
                        const { firstName, lastName } = rawLast
                            ? _splitFullName(rawName, rawLast)
                            : { firstName: String(rawName || '').trim(), lastName: '' };
                        if (!regNo || !firstName) {
                            failed++;
                            reasons.push(`Row ${idx + 2}: missing Register Number or Name`);
                            continue;
                        }

                        const regKey = regNo.trim().toUpperCase();
                        const rawPersonalEmail = _pickCol(r, ['Personal Email', 'Email', 'Mail', 'email']).trim();
                        const rawCollegeEmail = _pickCol(r, ['College Email', 'Official Email', 'College Mail ID', 'collegeEmail']).trim();
                        const pMailKey = rawPersonalEmail.toLowerCase();
                        const cMailKey = rawCollegeEmail.toLowerCase();

                        if (seenRegInFile.has(regKey) || (pMailKey && seenEmailInFile.has(pMailKey)) || (cMailKey && seenEmailInFile.has(cMailKey))) {
                            duplicateInFile++;
                            continue;
                        }
                        seenRegInFile.add(regKey);
                        if (pMailKey) seenEmailInFile.add(pMailKey);
                        if (cMailKey) seenEmailInFile.add(cMailKey);

                        if (existingByReg.has(regKey) || (pMailKey && existingEmails.has(pMailKey)) || (cMailKey && existingEmails.has(cMailKey))) {
                            alreadyExists++;
                            continue;
                        }

                        const dept = _pickCol(r, ['Department', 'Dept', 'Branch', 'department']) || 'CSE';
                        const course = _pickCol(r, ['Course', 'Class', 'Program', 'Degree', 'course']) || ('BTECH-' + dept.toUpperCase());
                        const rawSec = _pickCol(r, ['Section', 'Sec', 'Class Section', 'section']) || 'A';
                        const semRaw = _pickCol(r, ['Semester', 'Sem', 'semester']);
                        const sem = parseInt(semRaw || '3', 10) || 3;
                        const canonicalSec = typeof buildCanonicalStudentSection === 'function'
                            ? buildCanonicalStudentSection(course, dept, rawSec, sem)
                            : rawSec;

                        const safeRegSlug = regNo.toLowerCase().replace(/[^a-z0-9._-]/g, '');
                        const email = rawPersonalEmail || `${safeRegSlug}@example.com`;
                        const collegeEmail = rawCollegeEmail || `${safeRegSlug}@sece.ac.in`;

                        const payload = {
                            firstName,
                            lastName,
                            rollNumber,
                            registerNumber: regNo,
                            email,
                            collegeEmail,
                            phone: _pickCol(r, ['Mobile Number', 'Mobile', 'Phone', 'Phone No', 'phone']) || '9999999999',
                            parentPhone1: _pickCol(r, ['Parent 1 Mobile', 'Parent Phone 1', 'Parent Mobile 1', 'Parent Phone', 'parentPhone1']) || '9999999999',
                            parentPhone2: _pickCol(r, ['Parent 2 Mobile', 'Parent Phone 2', 'Parent Mobile 2', 'parentPhone2']) || null,
                            residentType: _pickCol(r, ['Resident Type', 'Hostel/Day Scholar', 'residentType']) || 'Day Scholar',
                            hostelBlock: _pickCol(r, ['Hostel Block', 'hostelBlock']) || null,
                            roomNumber: _pickCol(r, ['Room Number', 'Room No', 'roomNumber']) || null,
                            semester: sem,
                            department: { name: dept, code: dept.toUpperCase() },
                            course: { name: course },
                            section: { sectionName: canonicalSec }
                        };
                        const res = await apiFetch('/api/students', { method: 'POST', body: JSON.stringify(payload) });
                        if (res && res.ok) {
                            const savedStudent = await res.json().catch(() => null);
                            if (savedStudent) existingByReg.set(regKey, savedStudent);
                            existingEmails.add(email.toLowerCase());
                            existingEmails.add(collegeEmail.toLowerCase());
                            added++;
                        } else {
                            failed++;
                            let msg = res ? `HTTP ${res.status}` : 'Network error';
                            try {
                                const errObj = res ? await res.json() : null;
                                if (errObj && (errObj.message || errObj.error)) msg = errObj.message || errObj.error;
                            } catch (e) { }
                            reasons.push(`Row ${idx + 2} (${regNo}): ${msg}`);
                        }
                    }

                    if (typeof loadRecentStudents === 'function') await loadRecentStudents();
                    if (typeof window.renderStudentsRoster === 'function') await window.renderStudentsRoster();
                    if (typeof window.renderCredentialsList === 'function') window.renderCredentialsList();
                    if (typeof populateSectionSelects === 'function') await populateSectionSelects();
                    if (typeof window.loadAdvisorStudentSectionDetails === 'function') window.loadAdvisorStudentSectionDetails();

                    const removedParts = [];
                    if (duplicateInFile > 0) removedParts.push(`${duplicateInFile} duplicate(s) in file`);
                    if (alreadyExists > 0) removedParts.push(`${alreadyExists} already in DB`);
                    if (failed > 0) removedParts.push(`${failed} invalid`);
                    const remTxt = removedParts.length ? `; removed ${removedParts.join(', ')}` : '';
                    const summary = `Uploaded ${added} new student(s) to database${remTxt}.`;
                    showToast(added > 0 ? 'Student Import Complete' : 'No New Students to Import', summary, added > 0 ? 'success' : 'warning');
                    if (failed && reasons.length) {
                        console.warn('Student Excel import skipped rows:', reasons);
                        if (added === 0 && duplicateInFile === 0 && alreadyExists === 0) alert(`${summary}\n\n${reasons.slice(0, 5).join('\n')}`);
                    }
                } catch (err) {
                    const msg = err?.message || 'Invalid file uploaded for Students.';
                    showToast('Invalid Excel File', msg, 'danger');
                    alert(msg);
                } finally {
                    event.target.value = '';
                }
            };

            window.downloadFacultyExcel = async function () {
                try {
                    let teachers = [];
                    if (typeof apiFetch === 'function' && localStorage.getItem('jwt_token')) {
                        const res = await apiFetch('/api/teachers');
                        if (res && res.ok) {
                            const apiList = await res.json().catch(() => []);
                            if (Array.isArray(apiList) && apiList.length > 0) teachers = apiList;
                        }
                    }
                    if (!teachers.length && Array.isArray(window.staffDirectory) && window.staffDirectory.length > 0) {
                        teachers = window.staffDirectory;
                    }

                    const headers = [
                        'Faculty ID', 'Name', 'Designation',
                        'College Email', 'Mobile Number 1',
                        'Mobile Number 2', 'Department', 'Subject Handling'
                    ];

                    const rows = teachers.map(t => {
                        const dept = t.department ? (t.department.code || t.department.name || '') : (t.dept || '');
                        return {
                            'Faculty ID': t.employeeId || '',
                            'Name': _getFacultyDisplayName(t) === '-' ? '' : _getFacultyDisplayName(t),
                            'Designation': t.designation || '',
                            'College Email': t.collegeEmail || '',
                            'Mobile Number 1': t.phone1 || t.phone || '',
                            'Mobile Number 2': t.phone2 || '',
                            'Department': dept,
                            'Subject Handling': t.subjectHandling || t.subject || ''
                        };
                    });

                    window._exportRowsToExcel(headers, rows, 'Faculty', 'faculty_list', 'faculty record(s)');
                } catch (err) {
                    console.error('Error exporting faculty Excel:', err);
                    alert('Failed to download faculty Excel file: ' + (err.message || err));
                }
            };

            window.importFacultyExcel = async function (event) {
                const file = event.target.files?.[0];
                if (!file) return;
                const alertEl = document.getElementById('manageFacultyAlert');
                try {
                    if (!_isSupportedExcelUpload(file)) {
                        throw new Error('Invalid file uploaded for Faculty. Please select a valid .xlsx, .xls, or .csv file.');
                    }
                    const { rows, matrix } = await _readExcelTable(file);
                    _validateExcelUploadSchema('FACULTY', file, rows, matrix);
                    if (!rows.length) { alert('The selected file contains no faculty rows.'); return; }

                    const byEmpId = new Map();
                    const byCollegeEmail = new Map();
                    const byName = new Map();
                    const indexTeacher = (t) => {
                        if (!t) return;
                        const emp = String(t.employeeId || '').trim().toUpperCase();
                        const cEmail = String(t.collegeEmail || '').trim().toLowerCase();
                        const fullName = _getFacultyDisplayName(t).replace(/\s+/g, ' ').toLowerCase();
                        if (emp) byEmpId.set(emp, t);
                        if (cEmail) byCollegeEmail.set(cEmail, t);
                        if (fullName && fullName !== '-') byName.set(fullName, t);
                    };

                    const existRes = await apiFetch('/api/teachers').catch(() => null);
                    if (existRes && existRes.ok) {
                        const existList = await existRes.json().catch(() => []);
                        (Array.isArray(existList) ? existList : []).forEach(indexTeacher);
                    }

                    // Cross-check against enrolled students so Student rows are never imported as Faculty
                    const studentEmails = new Set();
                    const studentRegs = new Set();
                    const studentFullNames = new Set();
                    const stuRes = await apiFetch('/api/students').catch(() => null);
                    if (stuRes && stuRes.ok) {
                        const stuList = await stuRes.json().catch(() => []);
                        (Array.isArray(stuList) ? stuList : []).forEach(s => {
                            if (!s) return;
                            const reg = String(s.registerNumber || '').trim().toUpperCase();
                            const pMail = String(s.email || '').trim().toLowerCase();
                            const cMail = String(s.collegeEmail || '').trim().toLowerCase();
                            const fullN = `${s.firstName || ''} ${s.lastName || ''}`.trim().replace(/\s+/g, ' ').toLowerCase();
                            if (reg) studentRegs.add(reg);
                            if (pMail) studentEmails.add(pMail);
                            if (cMail) studentEmails.add(cMail);
                            if (fullN) studentFullNames.add(fullN);
                        });
                    }
                    const hasMatchedStudent = rows.some(r => {
                        const emp = _pickCol(r, ['Faculty ID', 'Employee ID', 'Emp ID', 'ID', 'employeeId']).trim().toUpperCase();
                        const cMail = _pickCol(r, ['College Email', 'Official Email', 'College Mail ID', 'Email', 'collegeEmail']).trim().toLowerCase();
                        const subj = _pickCol(r, ['Subject Handling', 'Subject', 'Subjects', 'subjectHandling']).trim();
                        const { firstName, lastName } = _splitFullName(
                            _pickCol(r, ['Name', 'Faculty Name', 'Full Name', 'First Name', 'firstName']),
                            _pickCol(r, ['Last Name', 'lastName'])
                        );
                        const fullN = `${firstName} ${lastName}`.trim().replace(/\s+/g, ' ').toLowerCase();
                        if ((emp && studentRegs.has(emp)) || (cMail && studentEmails.has(cMail))) {
                            return true;
                        }
                        return !emp && !subj && fullN && studentFullNames.has(fullN);
                    });
                    if (hasMatchedStudent) {
                        throw new Error('Invalid file uploaded for Faculty: this file contains enrolled Student details and cannot be imported into Faculty.');
                    }

                    const seenEmpInFile = new Set();
                    const seenEmailInFile = new Set();
                    const seenNameInFile = new Set();
                    let added = 0, duplicateInFile = 0, alreadyExists = 0, failed = 0;
                    const reasons = [];
                    for (let idx = 0; idx < rows.length; idx++) {
                        const r = rows[idx];
                        const rawEmpId = _pickCol(r, ['Faculty ID', 'Employee ID', 'Emp ID', 'ID', 'employeeId']).trim();
                        const rawCollegeEmail = _pickCol(r, ['College Email', 'Official Email', 'College Mail ID', 'Email', 'collegeEmail']).trim();
                        const rawDesignation = _pickCol(r, ['Designation', 'Role Title', 'Position', 'designation']).trim();
                        const rawName = _pickCol(r, ['Name', 'Faculty Name', 'Full Name', 'First Name', 'firstName']).trim();
                        const rawLast = _pickCol(r, ['Last Name', 'lastName']).trim();

                        const fullDisplayName = rawLast && !rawName.toLowerCase().endsWith(rawLast.toLowerCase())
                            ? `${rawName} ${rawLast}`.trim()
                            : rawName;
                        if (!fullDisplayName) {
                            failed++;
                            reasons.push(`Row ${idx + 2}: missing Faculty Name`);
                            continue;
                        }

                        const empKey = rawEmpId.toUpperCase();
                        const cMailKey = rawCollegeEmail.toLowerCase();
                        const fullKey = fullDisplayName.replace(/\s+/g, ' ').toLowerCase();

                        const dupInFile = (empKey && seenEmpInFile.has(empKey))
                            || (cMailKey && seenEmailInFile.has(cMailKey))
                            || (!empKey && !cMailKey && fullKey && seenNameInFile.has(fullKey));
                        if (dupInFile) {
                            duplicateInFile++;
                            continue;
                        }
                        if (empKey) seenEmpInFile.add(empKey);
                        if (cMailKey) seenEmailInFile.add(cMailKey);
                        if (fullKey) seenNameInFile.add(fullKey);

                        const existsInDb = (empKey && byEmpId.has(empKey))
                            || (cMailKey && byCollegeEmail.has(cMailKey))
                            || (!empKey && fullKey && byName.has(fullKey));
                        if (existsInDb) {
                            alreadyExists++;
                            continue;
                        }

                        const dept = _pickCol(r, ['Department', 'Dept', 'Branch', 'department']) || 'CSE';
                        const safeSlug = fullDisplayName.toLowerCase().replace(/[^a-z0-9]/g, '') || ('fac' + idx);
                        const collegeEmail = rawCollegeEmail || `${safeSlug}@sece.ac.in`;
                        const employeeId = rawEmpId || ('FAC' + Date.now().toString().slice(-5) + idx);

                        const payload = {
                            employeeId,
                            firstName: fullDisplayName,
                            lastName: '',
                            designation: rawDesignation,
                            collegeEmail,
                            phone1: _pickCol(r, ['Mobile Number 1', 'Mobile 1', 'Mobile Number', 'Phone', 'phone1']) || '9999999999',
                            phone2: _pickCol(r, ['Mobile Number 2', 'Mobile 2', 'phone2']) || '',
                            subjectHandling: _pickCol(r, ['Subject Handling', 'Subject', 'Subjects', 'subjectHandling']) || 'General',
                            department: { code: dept.toUpperCase(), name: dept }
                        };
                        const res = await apiFetch('/api/teachers', { method: 'POST', body: JSON.stringify(payload) });
                        if (res && res.ok) {
                            const savedTeacher = await res.json().catch(() => null);
                            if (savedTeacher) indexTeacher(savedTeacher);
                            added++;
                        } else {
                            failed++;
                            let msg = res ? `HTTP ${res.status}` : 'Network error';
                            try {
                                const errObj = res ? await res.json() : null;
                                if (errObj && (errObj.message || errObj.error)) msg = errObj.message || errObj.error;
                            } catch (e) { }
                            reasons.push(`Row ${idx + 2} (${firstName}): ${msg}`);
                        }
                    }

                    if (window.renderAdminFacultyDetails) window.renderAdminFacultyDetails();
                    if (window.loadAdminFullFaculty) await window.loadAdminFullFaculty();
                    if (window.renderCredentialsList) window.renderCredentialsList();
                    if (window.renderStaffAvailability) window.renderStaffAvailability();
                    if (window.renderManageClassAdvisors) window.renderManageClassAdvisors();
                    if (typeof window.invalidateTtSuggestionCatalog === 'function') window.invalidateTtSuggestionCatalog(true);

                    const removedParts = [];
                    if (duplicateInFile > 0) removedParts.push(`${duplicateInFile} duplicate(s) in file`);
                    if (alreadyExists > 0) removedParts.push(`${alreadyExists} already in DB`);
                    if (failed > 0) removedParts.push(`${failed} invalid`);
                    const remTxt = removedParts.length ? `; removed ${removedParts.join(', ')}` : '';
                    const summary = `Uploaded ${added} new faculty member(s) to database${remTxt}.`;
                    if (alertEl) {
                        alertEl.classList.remove('d-none');
                        alertEl.innerHTML = `<div class="alert ${added > 0 ? 'alert-success' : 'alert-warning'} py-2 px-3 small mb-2">${escapeHtml(summary)}</div>`;
                    }
                    showToast(added > 0 ? 'Faculty Import Complete' : 'No New Faculty to Import', summary, added > 0 ? 'success' : 'warning');
                    if (failed && reasons.length) {
                        console.warn('Faculty Excel import skipped rows:', reasons);
                        if (added === 0 && duplicateInFile === 0 && alreadyExists === 0) alert(`${summary}\n\n${reasons.slice(0, 5).join('\n')}`);
                    }
                } catch (err) {
                    const msg = err?.message || 'Invalid file uploaded for Faculty.';
                    if (alertEl) {
                        alertEl.classList.remove('d-none');
                        alertEl.innerHTML = `<div class="alert alert-danger py-2 px-3 small mb-2">${escapeHtml(msg)}</div>`;
                    }
                    showToast('Invalid Excel File', msg, 'danger');
                    alert(msg);
                } finally {
                    event.target.value = '';
                }
            };

            window.downloadTimetableExcel = function () {
                try {
                    loadBuilderTtColumns();
                    const section = window.currentTimetableSection || (typeof currentSection !== 'undefined' ? currentSection : 'timetable');
                    const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                    const activeCols = builderTtColumns.filter(c => !c.isBreak || c.key === 'ACT');
                    const headers = ['Day', ...activeCols.map(c => c.label || c.key)];

                    const rows = days.map(day => {
                        const row = { 'Day': day };
                        activeCols.forEach(col => {
                            const hLabel = col.label || col.key;
                            const input = document.getElementById(`ttb_${day}_${col.key}`);
                            row[hLabel] = input ? String(input.value || '').trim() : '';
                        });
                        return row;
                    });

                    const safePrefix = `${String(section).trim().replace(/[^a-zA-Z0-9_-]+/g, '_') || 'section'}_timetable`;
                    window._exportRowsToExcel(headers, rows, 'Timetable', safePrefix, 'timetable day row(s)');
                } catch (err) {
                    console.error('Error exporting builder timetable Excel:', err);
                    alert('Failed to download timetable Excel file: ' + (err.message || err));
                }
            };

            window.downloadFacultyTimetableExcel = function () {
                try {
                    let saved = {};
                    try { saved = JSON.parse(localStorage.getItem(_getFacultyTTKey()) || '{}'); } catch (e) { }
                    loadFacultyTtColumns(saved);

                    const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                    const activeCols = facultyTtColumns.filter(c => !c.isBreak || c.key === 'ACT');
                    const headers = ['Day', ...activeCols.map(c => c.label || c.key)];

                    const rows = days.map(day => {
                        const row = { 'Day': day };
                        const daySaved = (saved && saved[day]) || {};
                        activeCols.forEach(col => {
                            const hLabel = col.label || col.key;
                            const input = document.getElementById(`myTt_${day}_${col.key}`);
                            const rawVal = input ? input.value : (daySaved[col.key] || '');
                            row[hLabel] = String(rawVal || '').trim();
                        });
                        return row;
                    });

                    const uname = String(_getFacultyTTKey() || 'faculty').replace(/^sece_faculty_tt_/, '').replace(/[^a-zA-Z0-9_-]+/g, '_') || 'faculty';
                    window._exportRowsToExcel(headers, rows, 'Faculty Timetable', `${uname}_faculty_timetable`, 'faculty timetable row(s)');
                } catch (err) {
                    console.error('Error exporting faculty timetable Excel:', err);
                    alert('Failed to download faculty timetable Excel file: ' + (err.message || err));
                }
            };

            window.importFacultyTimetableExcel = async function (event) {
                const file = event.target.files?.[0];
                if (!file) return;
                try {
                    if (!_isSupportedExcelUpload(file)) {
                        throw new Error('Invalid file uploaded for Faculty Timetable. Please select a valid .xlsx, .xls, or .csv file.');
                    }
                    const { rows, matrix } = await _readExcelTable(file);
                    _validateExcelUploadSchema('TIMETABLE', file, rows, matrix);
                    if (!matrix.length) { alert('The selected Excel file has no rows.'); return; }

                    if (typeof window.renderMyTimetable === 'function' && !document.getElementById('myTt_Monday_P1')) {
                        window.renderMyTimetable();
                    }

                    loadFacultyTtColumns(typeof saved !== 'undefined' ? saved : null);
                    const activeCols = facultyTtColumns.filter(c => !c.isBreak || c.key === 'ACT');
                    const seenDaysInFile = new Set();
                    const seenCellsInFile = new Set();
                    let populatedNew = 0;
                    let skippedDuplicates = 0;
                    let skippedExisting = 0;

                    const applyParsedCell = (day, colKey, rawVal) => {
                        const cleanVal = /^(free|break|tea break|lunch break|-)$/i.test(rawVal) ? '' : String(rawVal || '').trim();
                        if (!cleanVal) return;
                        const cellKey = `${day}|${colKey}`;
                        if (seenCellsInFile.has(cellKey)) {
                            skippedDuplicates++;
                            return;
                        }
                        seenCellsInFile.add(cellKey);
                        const input = document.getElementById(`myTt_${day}_${colKey}`);
                        if (!input) return;
                        const curVal = String(input.value || '').trim();
                        if (curVal && !/^(free|break|tea break|lunch break|-)$/i.test(curVal)) {
                            skippedExisting++;
                            return;
                        }
                        let normalizedVal = cleanVal;
                        if (typeof window._parseFacultyCellTokens === 'function') {
                            const p = window._parseFacultyCellTokens(cleanVal);
                            if (p.subject && p.classStr) {
                                normalizedVal = [p.subject, p.classStr, p.venue].filter(Boolean).join(', ');
                            }
                        }
                        input.value = normalizedVal;
                        populatedNew++;
                    };

                    if (rows.length > 0 && _pickCol(rows[0], ['Day', 'Day Order', 'Weekday', 'day'])) {
                        rows.forEach(r => {
                            const day = _normalizeExcelDay(_pickCol(r, ['Day', 'Day Order', 'Weekday', 'day']));
                            if (!day) return;
                            const isDupDay = seenDaysInFile.has(day);
                            seenDaysInFile.add(day);
                            activeCols.forEach(col => {
                                const candidates = col.key === 'ACT'
                                    ? ['Activity', 'ACT', col.label]
                                    : [`Period ${col.key.replace(/^P/, '')}`, col.key, col.label, col.key.replace(/^P/, '')];
                                const val = _pickCol(r, candidates);
                                if (isDupDay) {
                                    if (val && !/^(free|break|tea break|lunch break|-)$/i.test(val)) skippedDuplicates++;
                                } else {
                                    applyParsedCell(day, col.key, val);
                                }
                            });
                        });
                    } else {
                        const startIdx = (matrix[0] && /day/i.test(matrix[0][0] || '')) ? 1 : 0;
                        const headerRow = startIdx === 1 ? matrix[0] : [];
                        for (let r = startIdx; r < matrix.length; r++) {
                            const row = matrix[r];
                            const day = _normalizeExcelDay(row[0]);
                            if (!day) continue;
                            const isDupDay = seenDaysInFile.has(day);
                            seenDaysInFile.add(day);
                            for (let c = 1; c < row.length; c++) {
                                const hdr = String(headerRow[c] || '').toLowerCase();
                                if (/tea|lunch|break/.test(hdr)) continue;
                                let key = '';
                                if (/act/i.test(hdr)) {
                                    key = 'ACT';
                                } else {
                                    const pm = hdr.match(/([1-7])/);
                                    key = pm ? `P${pm[1]}` : (c <= 7 ? `P${c}` : '');
                                }
                                if (!key) continue;
                                const val = String(row[c] || '').trim();
                                if (isDupDay) {
                                    if (val && !/^(free|break|tea break|lunch break|-)$/i.test(val)) skippedDuplicates++;
                                } else {
                                    applyParsedCell(day, key, val);
                                }
                            }
                        }
                    }

                    if (populatedNew === 0 && skippedDuplicates === 0 && skippedExisting === 0) {
                        alert('No matching Day/Period cells found in the file. Ensure Column A has Day (Monday..Saturday) and columns include Period 1..7 (or P1..P7).');
                        return;
                    }

                    const removedParts = [];
                    if (skippedDuplicates > 0) removedParts.push(`${skippedDuplicates} duplicate(s) in file`);
                    if (skippedExisting > 0) removedParts.push(`${skippedExisting} already in DB`);
                    const remTxt = removedParts.length ? `; removed ${removedParts.join(', ')}` : '';
                    if (populatedNew > 0 && typeof window.saveMyTimetable === 'function') {
                        await window.saveMyTimetable();
                    }
                    showToast(
                        populatedNew > 0 ? 'Timetable Imported' : 'No New Periods to Import',
                        `Uploaded ${populatedNew} new slot(s)${remTxt}.`,
                        populatedNew > 0 ? 'success' : 'warning'
                    );
                } catch (err) {
                    const msg = err?.message || 'Invalid file uploaded for Faculty Timetable.';
                    showToast('Invalid Excel File', msg, 'danger');
                    alert(msg);
                } finally {
                    event.target.value = '';
                }
            };

            window.importFacultyTimetablePdfOrImage = async function (event) {
                const file = event?.target?.files?.[0];
                if (!file) return;

                const statusEl = document.getElementById('facultyAiExtractStatus');
                const previewWrap = document.getElementById('facultyAiPreviewWrap');
                const previewImg = document.getElementById('facultyAiPreviewImg');

                const clearFacultyPreview = () => {
                    if (previewImg) {
                        previewImg.removeAttribute('src');
                        previewImg.classList.add('d-none');
                    }
                    if (previewWrap) {
                        previewWrap.classList.add('d-none');
                    }
                };

                clearFacultyPreview();

                if (!_isSupportedTtUploadFile(file)) {
                    if (statusEl) {
                        statusEl.className = 'small mt-2 text-danger fw-semibold';
                        statusEl.innerHTML = `<i class="fa-solid fa-triangle-exclamation me-1"></i>${_INVALID_TT_FILE_MSG}`;
                    }
                    showToast('Invalid Timetable File', _INVALID_TT_FILE_MSG, 'danger');
                    alert(_INVALID_TT_FILE_MSG);
                    if (event?.target) event.target.value = '';
                    return;
                }

                if (statusEl) {
                    statusEl.className = 'small mt-2 text-info';
                    statusEl.innerHTML = '<span class="spinner-border spinner-border-sm me-2"></span>Validating and extracting timetable from uploaded file...';
                }

                try {
                    const formData = new FormData();
                    formData.append('file', file);
                    const token = (localStorage.getItem('jwt_token') || '').trim();
                    const headers = token ? { 'Authorization': 'Bearer ' + token } : {};

                    const res = await fetch('/api/timetable/upload-image', {
                        method: 'POST',
                        headers,
                        body: formData
                    });
                    const payload = await res.json().catch(() => ({}));
                    if (!res.ok) {
                        throw new Error(payload.error || _INVALID_TT_FILE_MSG);
                    }

                    const previewSrc = payload.previewImage || (file.type && file.type.startsWith('image/') ? URL.createObjectURL(file) : '');
                    let ttData = payload.data || null;
                    let modeNote = payload.extractionMode === 'PDF_TEXT'
                        ? 'Extracted from PDF text table.'
                        : (payload.extractionMode === 'GEMINI_AI' ? 'Extracted via AI vision.' : '');

                    if (!ttData && payload.needsClientOcr && previewSrc) {
                        if (statusEl) {
                            statusEl.innerHTML = '<span class="spinner-border spinner-border-sm me-2"></span>Validating image and running OCR to detect timetable periods...';
                        }
                        try {
                            ttData = await _extractGridViaClientOcr(previewSrc);
                            if (ttData) {
                                modeNote = 'Image extracted and OCR-parsed.';
                            }
                        } catch (ocrErr) {
                            console.warn('Faculty OCR warning:', ocrErr);
                            ttData = null;
                        }
                    }

                    const validation = _validateExtractedTimetableData(ttData);
                    if (!validation.valid) {
                        throw new Error(_INVALID_TT_FILE_MSG);
                    }

                    // Show preview image only after confirming the uploaded file is a valid timetable
                    if (previewSrc && previewImg && previewWrap) {
                        previewImg.src = previewSrc;
                        previewImg.classList.remove('d-none');
                        previewWrap.classList.remove('d-none');
                    }

                    if (typeof window.renderMyTimetable === 'function') {
                        window.renderMyTimetable();
                    }

                    loadFacultyTtColumns(typeof saved !== 'undefined' ? saved : null);
                    const periodKeys = facultyTtColumns
                        .filter(col => !col.isBreak && col.key !== 'ACT')
                        .map(col => col.key);

                    const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                    let totalEntries = 0;

                    days.forEach(day => {
                        const periods = Array.isArray(ttData[day]) ? ttData[day] : [];
                        for (let p = 0; p < 7; p++) {
                            const colKey = periodKeys[p] || (`P${p + 1}`);
                            const input = document.getElementById(`myTt_${day}_${colKey}`);
                            if (!input) continue;

                            const item = periods[p];
                            if (item && item.sub && item.sub.toUpperCase() !== 'FREE' && item.sub.toUpperCase() !== 'BREAK') {
                                const val = [item.sub, item.faculty, item.venue].filter(Boolean).join(', ');
                                input.value = val;
                                if (val) totalEntries++;
                            } else {
                                input.value = '';
                            }
                        }
                    });

                    if (statusEl) {
                        statusEl.className = 'small mt-2 text-success fw-semibold';
                        statusEl.innerHTML = `<i class="fa-solid fa-circle-check me-1"></i>${modeNote || 'Scan completed!'} Detected ${totalEntries} period(s). Review cells below and click <strong>Save Timetable</strong>.`;
                    }
                    showToast('Scan Completed', `Extracted ${totalEntries} timetable cell(s). Review and click Save Timetable.`);
                } catch (err) {
                    console.error('Faculty PDF/Image scan error:', err);
                    clearFacultyPreview();
                    if (event?.target) event.target.value = '';
                    const errMsg = (err && err.message) ? err.message : _INVALID_TT_FILE_MSG;
                    if (statusEl) {
                        statusEl.className = 'small mt-2 text-danger fw-semibold';
                        statusEl.innerHTML = `<i class="fa-solid fa-triangle-exclamation me-1"></i>${errMsg}`;
                    }
                    showToast('Invalid Timetable File', errMsg, 'danger');
                    alert(errMsg);
                }
            };

            // =========================
            // ADMIN: VIEW & EDIT FACULTY TIMETABLE + TARGETED FACULTY NOTIFICATIONS
            // =========================
            function _defaultFacultyTtColumnsList() {
                return [
                    { key: 'P1', label: 'Period 1', isBreak: false, defTime: '08.40 - 09.40' },
                    { key: 'P2', label: 'Period 2', isBreak: false, defTime: '09.40 - 10.40' },
                    { key: 'TEA', label: 'Tea Break', isBreak: true, defTime: '10.40 - 11.00' },
                    { key: 'P3', label: 'Period 3', isBreak: false, defTime: '11.00 - 12.00' },
                    { key: 'P4', label: 'Period 4', isBreak: false, defTime: '12.00 - 01.00' },
                    { key: 'LUNCH', label: 'Lunch Break', isBreak: true, defTime: '01.00 - 01.40' },
                    { key: 'P5', label: 'Period 5', isBreak: false, defTime: '01.40 - 02.30' },
                    { key: 'ACT', label: 'Activity', isBreak: false, defTime: 'Activity' },
                    { key: 'P6', label: 'Period 6', isBreak: false, defTime: '02.30 - 03.20' },
                    { key: 'P7', label: 'Period 7', isBreak: false, defTime: '03.20 - 04.10' }
                ];
            }

            function _parseJsonSafe(str, fallback) {
                try {
                    const v = JSON.parse(str);
                    return v && typeof v === 'object' ? v : fallback;
                } catch (_) {
                    return fallback;
                }
            }

            window.syncFacultyPersonalTtFromBackend = async function (targetUsername) {
                const uname = String(targetUsername || localStorage.getItem('sece_logged_in_user') || '').trim().toLowerCase();
                if (!uname) return null;
                try {
                    const body = await operationsApiRequest(`/api/operations/faculty-timetables/${encodeURIComponent(uname)}`);
                    if (body && body.dataJson && body.dataJson !== '{}') {
                        const parsed = _parseJsonSafe(body.dataJson, null);
                        if (parsed && Object.keys(parsed).length > 0) {
                            localStorage.setItem('faculty_personal_tt_' + uname, body.dataJson);
                            if (Array.isArray(parsed._columns) && parsed._columns.length > 0) {
                                localStorage.setItem('faculty_tt_cols_faculty_personal_tt_' + uname, JSON.stringify(parsed._columns));
                            }
                            return parsed;
                        }
                    }
                } catch (e) {
                    console.warn('Unable to sync faculty timetable from backend:', e);
                }
                return null;
            };

            let _adminFacTtColumns = [];
            let _adminFacTtTeachers = [];
            let _adminFacTtSnapshot = {};

            window.openAdminFacultyTimetableModal = async function () {
                if (window._adminFacTtOpeningPromise) return window._adminFacTtOpeningPromise;
                window._adminFacTtOpeningPromise = (async () => {
                    try {
                        const sel = document.getElementById('adminFacTtSelect');
                        const alertBox = document.getElementById('adminFacTtAlert');
                        const noteEl = document.getElementById('adminFacTtNote');
                        const notifyDayEl = document.getElementById('adminFacTtNotifyDay');
                        if (alertBox) alertBox.classList.add('d-none');
                        if (noteEl) noteEl.value = '';
                        if (notifyDayEl) notifyDayEl.value = 'AUTO';
                        if (!sel) return;

                        sel.innerHTML = '<option value="">-- Loading Faculty --</option>';
                        let teachers = [];
                        try {
                            const token = localStorage.getItem('jwt_token') || '';
                            const headers = token ? { 'Authorization': 'Bearer ' + token } : {};
                            const res = await fetch('/api/teachers', { headers });
                            if (res.ok) teachers = await res.json();
                        } catch (e) {
                            console.warn('Could not load teachers from backend:', e);
                        }
                        if (!Array.isArray(teachers) || teachers.length === 0) {
                            teachers = (window.staffDirectory || []).map(s => ({
                                id: null,
                                employeeId: buildGeneratedUsername('FACULTY', s.name),
                                name: s.displayName || s.name,
                                displayName: s.displayName || s.name,
                                department: { code: s.dept || '' },
                                user: { username: buildGeneratedUsername('FACULTY', s.name) }
                            }));
                        }

                        _adminFacTtTeachers = teachers.filter(t =>
                            ((t.user && t.user.username) || t.employeeId || t.username)
                            && !(t.user && t.user.role === 'ROLE_STUDENT')
                        );
                        if (_adminFacTtTeachers.length === 0) {
                            sel.innerHTML = '<option value="">No faculty members found</option>';
                            return;
                        }

                        sel.innerHTML = _adminFacTtTeachers.map(t => {
                            const uname = ((t.user && t.user.username) || t.username || t.employeeId || '').toLowerCase();
                            const disp = t.displayName || t.name || `${t.firstName || ''} ${t.lastName || ''}`.trim() || uname;
                            const dept = t.department ? (t.department.code || t.department.name || '') : (t.dept || '');
                            return `<option value="${uname}">${disp}${dept ? ' (' + dept + ')' : ''} [${uname}]</option>`;
                        }).join('');

                        await window.loadAdminFacultyTimetable();
                    } finally {
                        window._adminFacTtOpeningPromise = null;
                    }
                })();
                return window._adminFacTtOpeningPromise;
            };

            function _renderAdminFacTtGrid(saved) {
                const thead = document.getElementById('adminFacTtHead');
                const tbody = document.getElementById('adminFacTtBody');
                if (!thead || !tbody) return;

                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                const headers = saved._headers || {};
                const esc = v => String(v || '').replace(/"/g, '&quot;');

                let thHtml = '<tr><th style="width: 95px;">Day</th>';
                _adminFacTtColumns.forEach((col, i) => {
                    const timeVal = headers[col.key] || col.defTime || '';
                    if (col.isBreak && col.key !== 'ACT') {
                        thHtml += `<th class="text-warning position-relative">
                <div class="d-flex justify-content-between px-1 mb-1">
                    ${i > 0 ? `<i class="fa-solid fa-caret-left" style="cursor:pointer" onclick="window.swapAdminFacultyCol(${i}, -1)"></i>` : `<span></span>`}
                    ${i < _adminFacTtColumns.length - 1 ? `<i class="fa-solid fa-caret-right" style="cursor:pointer" onclick="window.swapAdminFacultyCol(${i}, 1)"></i>` : `<span></span>`}
                </div>
                ${col.label}
                <input type="text" id="adminFacTtHdr_${col.key}" class="form-control form-control-sm bg-dark text-warning border-secondary text-center mt-1" style="font-size: 0.72rem; padding: 0.2rem;" value="${esc(timeVal)}" />
            </th>`;
                    } else {
                        thHtml += `<th class="position-relative">
                <div class="d-flex justify-content-between px-1 text-muted mb-1">
                    ${i > 0 ? `<i class="fa-solid fa-caret-left" style="cursor:pointer" onclick="window.swapAdminFacultyCol(${i}, -1)"></i>` : `<span></span>`}
                    <i class="fa-solid fa-trash text-danger" style="cursor:pointer" onclick="window.removeAdminFacultyCol(${i})"></i>
                    ${i < _adminFacTtColumns.length - 1 ? `<i class="fa-solid fa-caret-right" style="cursor:pointer" onclick="window.swapAdminFacultyCol(${i}, 1)"></i>` : `<span></span>`}
                </div>
                <input type="text" value="${esc(col.label)}" class="form-control form-control-sm bg-transparent border-0 text-white text-center p-0 mb-1" onchange="window.updateAdminFacultyColLabel(${i}, this.value)" style="font-size: 0.8rem; font-weight: bold;" />
                <input type="text" id="adminFacTtHdr_${col.key}" class="form-control form-control-sm bg-dark text-white border-secondary text-center mt-1" style="font-size: 0.72rem; padding: 0.2rem;" value="${esc(timeVal)}" />
            </th>`;
                    }
                });
                thHtml += '</tr>';
                thead.innerHTML = thHtml;

                let bodyHtml = '';
                days.forEach(day => {
                    const d = saved[day] || {};
                    bodyHtml += `<tr><td class="align-middle text-white fw-bold">${day}</td>`;
                    _adminFacTtColumns.forEach(col => {
                        if (col.isBreak && col.key !== 'ACT') {
                            bodyHtml += `<td class="align-middle text-muted small text-center">${col.label.toUpperCase()}</td>`;
                        } else {
                            bodyHtml += `<td><input type="text" autocomplete="off" id="adminFacTt_${day}_${col.key}" class="form-control form-control-sm bg-dark text-white border-secondary text-center" value="${esc(d[col.key])}" placeholder="FREE" /></td>`;
                        }
                    });
                    bodyHtml += '</tr>';
                });
                tbody.innerHTML = bodyHtml;
            }

            function _collectAdminFacTtData() {
                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                const data = { _headers: {}, _columns: _adminFacTtColumns };
                _adminFacTtColumns.forEach(col => {
                    data._headers[col.key] = (document.getElementById('adminFacTtHdr_' + col.key) || {}).value || col.defTime || '';
                });
                days.forEach(day => {
                    data[day] = {};
                    _adminFacTtColumns.forEach(col => {
                        if (!col.isBreak || col.key === 'ACT') {
                            const el = document.getElementById(`adminFacTt_${day}_${col.key}`);
                            data[day][col.key] = el ? el.value.trim() : '';
                        }
                    });
                });
                return data;
            }

            window.loadAdminFacultyTimetable = async function () {
                const sel = document.getElementById('adminFacTtSelect');
                const metaEl = document.getElementById('adminFacTtMeta');
                const alertBox = document.getElementById('adminFacTtAlert');
                if (alertBox) alertBox.classList.add('d-none');
                if (!sel || !sel.value) return;

                const uname = sel.value.toLowerCase();
                const teacher = _adminFacTtTeachers.find(t => ((t.user && t.user.username) || t.username || t.employeeId || '').toLowerCase() === uname);
                const dispName = teacher ? (teacher.displayName || teacher.name || `${teacher.firstName || ''} ${teacher.lastName || ''}`.trim()) : uname;
                const dept = teacher && teacher.department ? (teacher.department.name || teacher.department.code || '') : '';
                if (metaEl) {
                    metaEl.innerHTML = `<i class="fa-solid fa-user-tie me-1"></i> Viewing timetable for <strong>${dispName}</strong> (${uname})${dept ? ` &bull; ${dept}` : ''}`;
                }

                let saved = await window.syncFacultyPersonalTtFromBackend(uname);
                if (!saved) {
                    saved = _parseJsonSafe(localStorage.getItem('faculty_personal_tt_' + uname) || '{}', {});
                }

                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                const hasPersonalData = days.some(d => saved[d] && Object.values(saved[d]).some(v => v && String(v).trim()));

                if (!hasPersonalData && teacher && teacher.id) {
                    try {
                        const ttRes = await apiFetch(`/api/timetable/teacher/${teacher.id}`);
                        if (ttRes.ok) {
                            const entries = await ttRes.json();
                            if (Array.isArray(entries) && entries.length > 0) {
                                entries.forEach(entry => {
                                    if (!entry.day || !entry.slotNumber) return;
                                    if (!saved[entry.day]) saved[entry.day] = {};
                                    const sub = entry.subjectName || entry.subjectCode || '';
                                    const sec = entry.sectionName || '';
                                    const room = entry.roomNumber || entry.labName || '';
                                    saved[entry.day]['P' + entry.slotNumber] = [sub, sec, room].filter(Boolean).join(', ');
                                });
                            }
                        }
                    } catch (e) {
                        console.warn('Could not load teacher schedule entries:', e);
                    }
                }

                if (Array.isArray(saved._columns) && saved._columns.length > 0) {
                    _adminFacTtColumns = JSON.parse(JSON.stringify(saved._columns));
                } else {
                    const savedCols = _parseJsonSafe(localStorage.getItem('faculty_tt_cols_faculty_personal_tt_' + uname) || 'null', null);
                    _adminFacTtColumns = (Array.isArray(savedCols) && savedCols.length > 0) ? savedCols : _defaultFacultyTtColumnsList();
                }

                _adminFacTtSnapshot = {};
                days.forEach(day => {
                    _adminFacTtSnapshot[day] = { ...(saved[day] || {}) };
                });

                _renderAdminFacTtGrid(saved);
            };

            window.addAdminFacultyPeriodCol = function () {
                const current = _collectAdminFacTtData();
                const newIdx = _adminFacTtColumns.length + 1;
                _adminFacTtColumns.push({
                    key: 'P' + newIdx + '_' + Date.now().toString().slice(-4),
                    label: 'Period ' + newIdx,
                    isBreak: false,
                    defTime: '00.00 - 00.00'
                });
                _renderAdminFacTtGrid(current);
            };

            window.swapAdminFacultyCol = function (idx, dir) {
                if (idx + dir < 0 || idx + dir >= _adminFacTtColumns.length) return;
                const current = _collectAdminFacTtData();
                const tmp = _adminFacTtColumns[idx];
                _adminFacTtColumns[idx] = _adminFacTtColumns[idx + dir];
                _adminFacTtColumns[idx + dir] = tmp;
                _renderAdminFacTtGrid(current);
            };

            window.removeAdminFacultyCol = function (idx) {
                if (!confirm('Remove this period column?')) return;
                const current = _collectAdminFacTtData();
                _adminFacTtColumns.splice(idx, 1);
                _renderAdminFacTtGrid(current);
            };

            window.updateAdminFacultyColLabel = function (idx, val) {
                if (_adminFacTtColumns[idx]) _adminFacTtColumns[idx].label = val;
            };

            window.saveAdminFacultyTimetable = async function () {
                const sel = document.getElementById('adminFacTtSelect');
                const alertBox = document.getElementById('adminFacTtAlert');
                const noteEl = document.getElementById('adminFacTtNote');
                const notifyDayEl = document.getElementById('adminFacTtNotifyDay');
                if (!sel || !sel.value) {
                    alert('Please select a faculty member first.');
                    return;
                }

                const uname = sel.value.toLowerCase();
                const teacher = _adminFacTtTeachers.find(t => ((t.user && t.user.username) || t.username || t.employeeId || '').toLowerCase() === uname);
                const dispName = teacher ? (teacher.displayName || teacher.name || `${teacher.firstName || ''} ${teacher.lastName || ''}`.trim()) : uname;
                const customNote = noteEl ? noteEl.value.trim() : '';
                const manualNotifyDay = notifyDayEl ? notifyDayEl.value : 'AUTO';

                const data = _collectAdminFacTtData();
                if (typeof window._findInvalidFacultyCells === 'function') {
                    const invalidCells = window._findInvalidFacultyCells(data, _adminFacTtColumns);
                    if (invalidCells.length > 0) {
                        const first = invalidCells[0];
                        const warnMsg = `${first.day} ${first.colLabel} ("${first.rawVal}") is missing the Subject name for ${first.classStr || 'that class'}. Please select which subject is handled for that class.`;
                        if (alertBox) {
                            alertBox.className = 'alert alert-warning small py-2 mb-2';
                            alertBox.innerText = warnMsg;
                        }
                        alert(warnMsg);
                        const badInput = document.getElementById(`adminFacTt_${first.day}_${first.colKey}`);
                        if (badInput) badInput.focus();
                        return;
                    }
                }
                if (typeof window._normalizeFacultyGridBeforeSave === 'function') {
                    window._normalizeFacultyGridBeforeSave(data, _adminFacTtColumns, 'adminFacTt');
                }
                const jsonStr = JSON.stringify(data);
                localStorage.setItem('faculty_tt_cols_faculty_personal_tt_' + uname, JSON.stringify(_adminFacTtColumns));

                let saveRes;
                try {
                    saveRes = await window._persistFacultyTimetableWithSync(uname, jsonStr, 'faculty_personal_tt_' + uname);
                } catch (err) {
                    saveRes = { ok: false, error: err.message || 'Failed to save timetable on server.' };
                }
                if (!saveRes || !saveRes.ok) {
                    if (alertBox) {
                        alertBox.className = 'alert alert-danger small py-2 mb-2';
                        alertBox.innerText = 'Error saving timetable: ' + (saveRes ? saveRes.error : 'Server error');
                    }
                    if (saveRes && saveRes.status === 409) {
                        alert(saveRes.error);
                    }
                    return;
                }
                const adminSyncInfo = (saveRes.data && saveRes.data.studentSync && Array.isArray(saveRes.data.studentSync.affectedSections) && saveRes.data.studentSync.affectedSections.length > 0)
                    ? ` Synced Student TT: ${saveRes.data.studentSync.affectedSections.join(', ')}.`
                    : '';

                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                const changedDays = [];
                days.forEach(day => {
                    const before = _adminFacTtSnapshot[day] || {};
                    const after = data[day] || {};
                    const periodChanges = [];
                    _adminFacTtColumns.forEach(col => {
                        if (col.isBreak && col.key !== 'ACT') return;
                        const prevVal = String(before[col.key] || '').trim();
                        const nextVal = String(after[col.key] || '').trim();
                        if (prevVal !== nextVal) {
                            periodChanges.push(`${col.label}: ${nextVal || 'FREE'}`);
                        }
                    });
                    if (periodChanges.length > 0) {
                        changedDays.push({ day, summary: periodChanges.join('; ') });
                    }
                });

                if (manualNotifyDay && manualNotifyDay !== 'AUTO' && !changedDays.some(c => c.day === manualNotifyDay)) {
                    changedDays.push({ day: manualNotifyDay, summary: customNote || 'Schedule updated by Admin' });
                } else if (changedDays.length === 0 && customNote) {
                    const fallbackDay = getTodayDayName() === 'Sunday' ? 'Monday' : getTodayDayName();
                    changedDays.push({ day: fallbackDay, summary: customNote });
                }

                for (const ch of changedDays) {
                    const reason = `Timetable changed by Admin for ${ch.day}${customNote ? ` (${customNote})` : ''}: ${ch.summary}`;
                    await savePeriodNotificationToAPI({
                        date: getDateForDayName(ch.day),
                        day: ch.day,
                        period: 0,
                        section: ch.summary,
                        originalFaculty: uname,
                        staff: dispName,
                        subject: reason,
                        reason: reason,
                        source: 'admin_faculty_tt_change'
                    });
                }

                days.forEach(day => {
                    _adminFacTtSnapshot[day] = { ...(data[day] || {}) };
                });
                if (noteEl) noteEl.value = '';
                if (notifyDayEl) notifyDayEl.value = 'AUTO';

                const notifiedText = (changedDays.length > 0
                    ? `Saved timetable for ${dispName} and notified for: ${changedDays.map(c => c.day).join(', ')}.`
                    : `Saved timetable for ${dispName}. (No day changes detected to notify.)`) + adminSyncInfo;

                if (alertBox) {
                    alertBox.className = 'alert alert-success small py-2 mb-2';
                    alertBox.innerText = notifiedText;
                }
                showToast('Faculty Timetable Updated', notifiedText);
            };

            function getFacultyAdminTtNotifications() {
                if (currentUserRole !== 'FACULTY') return [];
                const uname = String(localStorage.getItem('sece_logged_in_user') || '').trim().toLowerCase();
                let userNameAlt = '';
                try {
                    const ui = JSON.parse(localStorage.getItem('user_info') || '{}');
                    if (ui && ui.name) userNameAlt = String(ui.name).trim().toLowerCase();
                } catch (_) { }

                const all = loadPeriodNotifications();
                return all.filter(n => {
                    if (n.source !== 'admin_faculty_tt_change') return false;
                    const targetUser = String(n.originalFaculty || '').trim().toLowerCase();
                    const targetName = String(n.staff || '').trim().toLowerCase();
                    return (uname && targetUser === uname) || (userNameAlt && targetName === userNameAlt);
                });
            }

            window.renderFacultyAdminTtBanner = function () {
                const banner = document.getElementById('facultyAdminTtChangeBanner');
                if (!banner) return;
                const notifs = getFacultyAdminTtNotifications();
                if (currentUserRole !== 'FACULTY' || notifs.length === 0) {
                    banner.classList.add('d-none');
                    banner.innerHTML = '';
                    return;
                }

                banner.classList.remove('d-none');
                banner.innerHTML = notifs.map(n => `
        <div class="alert alert-warning d-flex align-items-center justify-content-between gap-3 shadow-sm mb-2" role="alert" style="border-left: 4px solid #f59e0b;">
            <div>
                <h6 class="alert-heading mb-1 fw-bold">
                    <i class="fa-solid fa-bell me-2"></i>Timetable Changed by Admin (${n.day || ''}${n.date ? ' - ' + n.date : ''})
                </h6>
                <p class="mb-0 small text-dark">${n.reason || n.section || 'Your timetable was updated by Admin.'}</p>
            </div>
            <button type="button" class="btn btn-sm btn-outline-dark flex-shrink-0" onclick="window.dismissFacultyAdminTtNotif?.('${n._id || ''}')">
                <i class="fa-solid fa-check me-1"></i>Dismiss
            </button>
        </div>
    `).join('');
            };

            window.dismissFacultyAdminTtNotif = async function (id) {
                const all = loadPeriodNotifications();
                const target = all.find(n => String(n._id || '') === String(id || '') && n.source === 'admin_faculty_tt_change');
                if (target) {
                    await deletePeriodNotificationFromAPI(target);
                }
                window.renderFacultyAdminTtBanner();
                if (typeof renderAdminLeaveNotifications === 'function') renderAdminLeaveNotifications();
                if (typeof updateAnnouncementTicker === 'function') updateAnnouncementTicker();
            };

            if (window.__facultyAdminTtPollInterval) clearInterval(window.__facultyAdminTtPollInterval);
            window.__facultyAdminTtPollInterval = setInterval(() => {
                if (localStorage.getItem('sece_logged_in_role') === 'FACULTY' && localStorage.getItem('jwt_token')) {
                    if (typeof fetchPeriodNotificationsFromAPI === 'function') {
                        fetchPeriodNotificationsFromAPI().then(() => {
                            if (typeof window.renderFacultyAdminTtBanner === 'function') window.renderFacultyAdminTtBanner();
                            if (typeof updateAnnouncementTicker === 'function') updateAnnouncementTicker();
                        });
                    }
                }
            }, 30000);

            // =========================
            // ADMIN: UPLOAD PDF/IMAGE & ASSIGN TO CLASS
            // =========================
            function _detectDayFromOcrText(text) {
                const trimmed = String(text || '').trim().toLowerCase().replace(/[^a-z\s]/g, ' ').trim();
                if (!trimmed) return null;
                if (/^(mon|monday)\b/.test(trimmed)) return 'Monday';
                if (/^(tue|tues|tuesday)\b/.test(trimmed)) return 'Tuesday';
                if (/^(wed|weds|wednesday)\b/.test(trimmed)) return 'Wednesday';
                if (/^(thu|thur|thurs|thursday)\b/.test(trimmed)) return 'Thursday';
                if (/^(fri|friday)\b/.test(trimmed)) return 'Friday';
                if (/^(sat|saturday)\b/.test(trimmed)) return 'Saturday';
                return null;
            }

            async function _extractGridViaClientOcr(imageSrc) {
                if (typeof Tesseract === 'undefined') {
                    return null;
                }
                const result = await Tesseract.recognize(imageSrc, 'eng');
                const words = (result && result.data && Array.isArray(result.data.words)) ? result.data.words : [];
                if (words.length === 0) return null;

                const fullText = String((result.data && result.data.text) || words.map(w => w.text || '').join(' ')).toLowerCase();

                const sorted = words
                    .filter(w => w.text && w.text.trim())
                    .map(w => ({
                        text: w.text.trim(),
                        x: w.bbox ? w.bbox.x0 : 0,
                        endX: w.bbox ? w.bbox.x1 : 0,
                        y: w.bbox ? (w.bbox.y0 + w.bbox.y1) / 2 : 0
                    }))
                    .sort((a, b) => a.y - b.y || a.x - b.x);

                const rows = [];
                for (const w of sorted) {
                    if (rows.length === 0 || Math.abs(rows[rows.length - 1][0].y - w.y) > 22) {
                        rows.push([w]);
                    } else {
                        rows[rows.length - 1].push(w);
                    }
                }

                const dayRows = {};
                let minX = Infinity, maxX = 0;
                for (const row of rows) {
                    row.sort((a, b) => a.x - b.x);
                    const day = _detectDayFromOcrText(row[0].text) || _detectDayFromOcrText(row.slice(0, 2).map(w => w.text).join(' '));
                    if (day && !dayRows[day]) {
                        dayRows[day] = row;
                        for (let i = 1; i < row.length; i++) {
                            minX = Math.min(minX, row[i].x);
                            maxX = Math.max(maxX, row[i].endX);
                        }
                    }
                }

                const dayCount = Object.keys(dayRows).length;
                if (dayCount < 3) return null;

                // Ensure detected day labels are aligned in the left Day column and ordered Mon -> Sat
                const dayOrder = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                const detectedDays = dayOrder.filter(d => !!dayRows[d]);
                const xs = detectedDays.map(d => dayRows[d][0].x).sort((a, b) => a - b);
                const medianDayX = xs[Math.floor(xs.length / 2)] || 0;
                const imgWidthEst = Math.max(maxX, ...sorted.map(w => w.endX), 400);
                const alignedDays = detectedDays.filter(d => Math.abs(dayRows[d][0].x - medianDayX) <= Math.max(120, imgWidthEst * 0.18));
                if (alignedDays.length < 3) return null;
                for (let i = 1; i < alignedDays.length; i++) {
                    if (dayRows[alignedDays[i]][0].y <= dayRows[alignedDays[i - 1]][0].y) {
                        return null;
                    }
                }

                // Reject non-timetable images such as flowcharts, architecture diagrams, or forms
                if (alignedDays.length < 5 && /\b(flowchart|flow\s+with\s+techniques|sequencediagram|technique\s*\/?\s*algorithm|bcrypthash|jwtfilter|spring\s*security|403\s*forbidden|409\s*conflict|cascade\s+cleanup|state\s+machine)\b/i.test(fullText)) {
                    return null;
                }

                const firstDayY = Math.min(...Object.values(dayRows).map(r => r[0].y));
                const centers = [];
                if (minX < maxX) {
                    const step = (maxX - minX) / 7;
                    for (let p = 0; p < 7; p++) centers.push(minX + step * (p + 0.5));
                } else {
                    for (let p = 0; p < 7; p++) centers.push(150 + p * 100);
                }

                // Refine period column centers from header row above Monday containing 1..7
                const hdrCandidates = rows
                    .filter(r => r[0].y < firstDayY - 10 && r[0].y >= firstDayY - 180)
                    .sort((a, b) => b[0].y - a[0].y);
                for (const row of hdrCandidates) {
                    const found = {};
                    for (const w of row) {
                        const clean = w.text.toUpperCase().replace(/^P/, '');
                        if (/^[1-7]$/.test(clean) && w.x > (minX === Infinity ? 80 : minX - 60)) {
                            found[parseInt(clean, 10)] = (w.x + w.endX) / 2;
                        }
                    }
                    if (Object.keys(found).length >= 5) {
                        for (let p = 1; p <= 7; p++) {
                            if (found[p] !== undefined) centers[p - 1] = found[p];
                        }
                        break;
                    }
                }

                // Compute approximate period column intervals [left, right] excluding Tea/Lunch gaps
                const halfW = [];
                for (let p = 0; p < 7; p++) {
                    const dL = p > 0 ? (centers[p] - centers[p - 1]) : (centers[1] - centers[0]);
                    const dR = p < 6 ? (centers[p + 1] - centers[p]) : (centers[6] - centers[5]);
                    halfW.push(Math.min(dL, dR) * 0.48);
                }

                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                const grid = {};
                days.forEach(day => {
                    grid[day] = Array.from({ length: 7 }, () => ({ sub: 'FREE', code: '', faculty: '', venue: '' }));
                    const row = dayRows[day];
                    if (!row || row.length < 2) return;
                    const buckets = Array.from({ length: 7 }, () => []);
                    for (let i = 1; i < row.length; i++) {
                        const w = row[i];
                        const up = w.text.toUpperCase().replace(/\s+/g, '');
                        if (up === 'TEA' || up === 'LUNCH' || up === 'BREAK' || up === 'TEABREAK' || up === 'LUNCHBREAK') continue;
                        if (/^\d{1,2}\.\d{2}$/.test(up) || up === 'AM' || up === 'PM' || up === 'TO') continue;
                        // Assign to every period overlapping bbox, or nearest period if none
                        let assigned = false;
                        for (let p = 0; p < 7; p++) {
                            const cL = centers[p] - halfW[p];
                            const cR = centers[p] + halfW[p];
                            if (w.endX >= cL + 2 && w.x <= cR - 2) {
                                buckets[p].push(w.text);
                                assigned = true;
                            }
                        }
                        if (!assigned) {
                            const center = (w.x + w.endX) / 2;
                            let bestIdx = 0, bestDist = Infinity;
                            for (let p = 0; p < 7; p++) {
                                const d = Math.abs(center - centers[p]);
                                if (d < bestDist) { bestDist = d; bestIdx = p; }
                            }
                            buckets[bestIdx].push(w.text);
                        }
                    }
                    for (let p = 0; p < 7; p++) {
                        const raw = buckets[p].join(' ').trim();
                        if (raw && raw !== '-' && raw.toUpperCase() !== 'FREE') {
                            const parts = raw.split(/[,|/]+/).map(s => s.trim());
                            grid[day][p] = {
                                sub: parts[0] || raw,
                                code: '',
                                faculty: parts[1] || '',
                                venue: parts[2] || ''
                            };
                        }
                    }
                });
                if (!_validateExtractedTimetableData(grid).valid) return null;
                return grid;
            }

            function _renderUploadAssignGrid(ttData) {
                const tbody = document.getElementById('uatGridBody');
                if (!tbody) return;
                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                const esc = v => String(v || '').replace(/"/g, '&quot;');

                tbody.innerHTML = days.map(day => {
                    const periods = (ttData && ttData[day]) ? ttData[day] : [];
                    let cells = '';
                    for (let p = 1; p <= 7; p++) {
                        const item = periods[p - 1];
                        let val = '';
                        if (item && item.sub && item.sub.toUpperCase() !== 'FREE' && item.sub.toUpperCase() !== 'BREAK') {
                            val = [item.sub, item.faculty, item.venue].filter(Boolean).join(', ');
                        }
                        cells += `<td><input type="text" id="uat_${day}_P${p}" class="form-control form-control-sm bg-dark text-white border-secondary text-center" value="${esc(val)}" placeholder="FREE" /></td>`;
                    }
                    return `<tr><td class="fw-bold text-white">${day}</td>${cells}</tr>`;
                }).join('');
            }

            window.updateUploadAssignSectionBadge = function () {
                const dept = (document.getElementById('uatDeptSelect')?.value || 'CSE').trim();
                const year = (document.getElementById('uatYearSelect')?.value || 'II').trim();
                const sec = (document.getElementById('uatSecInput')?.value || 'C').trim().toUpperCase();
                const sem = (document.getElementById('uatSemSelect')?.value || '3').trim();
                const fullName = `${year} ${dept} ${sec}`;
                const badge = document.getElementById('uatTargetSectionBadge');
                if (badge) badge.innerText = `${fullName} • Sem ${sem}`;

                // Auto-select existing advisor for that section if known
                const advisorSel = document.getElementById('uatAdvisorSelect');
                if (advisorSel && Array.isArray(window._uatTeachersCache)) {
                    const match = window._uatTeachersCache.find(t =>
                        t.classAdvisorFor && t.classAdvisorFor.trim().toLowerCase() === fullName.toLowerCase()
                    );
                    if (match) {
                        const val = (match.user && match.user.username) || match.employeeId || match.name;
                        if (val) advisorSel.value = val;
                    }
                }
            };

            window.openUploadAssignTtModal = async function () {
                const fileInput = document.getElementById('uatFileInput');
                const statusEl = document.getElementById('uatExtractStatus');
                const detailsEl = document.getElementById('uatDetailsSection');
                const previewWrap = document.getElementById('uatPreviewImgWrap');
                const alertEl = document.getElementById('uatAssignAlert');
                const advisorSel = document.getElementById('uatAdvisorSelect');

                if (fileInput) fileInput.value = '';
                if (statusEl) { statusEl.classList.add('d-none'); statusEl.innerHTML = ''; }
                if (detailsEl) detailsEl.classList.add('d-none');
                if (previewWrap) previewWrap.classList.add('d-none');
                if (alertEl) alertEl.classList.add('d-none');

                if (advisorSel) {
                    advisorSel.innerHTML = '<option value="">-- Select Class Advisor --</option>';
                    let teachers = [];
                    try {
                        const token = localStorage.getItem('jwt_token') || '';
                        const headers = token ? { 'Authorization': 'Bearer ' + token } : {};
                        const res = await fetch('/api/teachers', { headers });
                        if (res.ok) teachers = await res.json();
                    } catch (e) {
                        console.warn('Could not load teachers for advisor dropdown:', e);
                    }
                    if (!Array.isArray(teachers) || teachers.length === 0) {
                        teachers = (window.staffDirectory || []).map(s => ({
                            name: s.displayName || s.name,
                            displayName: s.displayName || s.name,
                            classAdvisorFor: s.classAdvisorFor || '',
                            department: { code: s.dept || '' },
                            user: { username: buildGeneratedUsername('FACULTY', s.name) }
                        }));
                    }
                    window._uatTeachersCache = teachers;
                    advisorSel.innerHTML = '<option value="">-- Select Class Advisor --</option>' + teachers.map(t => {
                        const val = (t.user && t.user.username) || t.employeeId || t.name;
                        const disp = t.displayName || t.name || `${t.firstName || ''} ${t.lastName || ''}`.trim() || val;
                        const dept = t.department ? (t.department.code || t.department.name || '') : '';
                        return `<option value="${val}">${disp}${dept ? ' (' + dept + ')' : ''}</option>`;
                    }).join('');
                }
                window.updateUploadAssignSectionBadge();
            };

            window.handleUploadAssignTtFile = async function (event) {
                const file = event.target.files?.[0];
                if (!file) return;

                const statusEl = document.getElementById('uatExtractStatus');
                const detailsEl = document.getElementById('uatDetailsSection');
                const previewWrap = document.getElementById('uatPreviewImgWrap');
                const previewImg = document.getElementById('uatPreviewImg');
                const alertEl = document.getElementById('uatAssignAlert');
                if (alertEl) alertEl.classList.add('d-none');

                const clearUatPreviewAndDetails = () => {
                    if (previewImg) previewImg.removeAttribute('src');
                    if (previewWrap) previewWrap.classList.add('d-none');
                    if (detailsEl) detailsEl.classList.add('d-none');
                };

                clearUatPreviewAndDetails();

                if (!_isSupportedTtUploadFile(file)) {
                    if (statusEl) {
                        statusEl.className = 'small mt-2 text-danger fw-semibold';
                        statusEl.innerHTML = `<i class="fa-solid fa-triangle-exclamation me-1"></i>${_INVALID_TT_FILE_MSG}`;
                    }
                    showToast('Invalid Timetable File', _INVALID_TT_FILE_MSG, 'danger');
                    alert(_INVALID_TT_FILE_MSG);
                    event.target.value = '';
                    return;
                }

                if (statusEl) {
                    statusEl.className = 'small mt-2 text-info';
                    statusEl.innerHTML = '<span class="spinner-border spinner-border-sm me-2"></span>Validating and extracting timetable from uploaded file...';
                }

                try {
                    const formData = new FormData();
                    formData.append('file', file);
                    const token = localStorage.getItem('jwt_token') || '';
                    const headers = token ? { 'Authorization': 'Bearer ' + token } : {};

                    const res = await fetch('/api/timetable/upload-image', {
                        method: 'POST',
                        headers,
                        body: formData
                    });
                    const payload = await res.json().catch(() => ({}));
                    if (!res.ok) {
                        throw new Error(payload.error || _INVALID_TT_FILE_MSG);
                    }

                    const previewSrc = payload.previewImage || (file.type.startsWith('image/') ? URL.createObjectURL(file) : '');
                    let ttData = payload.data || null;
                    let modeNote = payload.extractionMode === 'PDF_TEXT'
                        ? 'Extracted from PDF text table.'
                        : (payload.extractionMode === 'GEMINI_AI' ? 'Extracted via AI vision.' : '');

                    if (!ttData && payload.needsClientOcr && previewSrc) {
                        if (statusEl) {
                            statusEl.innerHTML = '<span class="spinner-border spinner-border-sm me-2"></span>Validating image and running OCR to detect timetable periods...';
                        }
                        try {
                            ttData = await _extractGridViaClientOcr(previewSrc);
                            if (ttData) {
                                modeNote = 'Image extracted and OCR-parsed. Please verify cells & select Class, Year, Section, and Class Advisor.';
                            }
                        } catch (ocrErr) {
                            console.warn('Client OCR warning:', ocrErr);
                            ttData = null;
                        }
                    }

                    const validation = _validateExtractedTimetableData(ttData);
                    if (!validation.valid) {
                        throw new Error(_INVALID_TT_FILE_MSG);
                    }

                    // Show preview image & grid only after validating that the uploaded file is a real timetable
                    if (previewSrc && previewImg && previewWrap) {
                        previewImg.src = previewSrc;
                        previewWrap.classList.remove('d-none');
                    }

                    _renderUploadAssignGrid(ttData);
                    if (detailsEl) detailsEl.classList.remove('d-none');

                    // Pre-fill Class / Department, Year, Section, and Class Advisor if extracted from PDF
                    if (payload.metadata) {
                        const m = payload.metadata;
                        const deptEl = document.getElementById('uatDeptSelect');
                        const yearEl = document.getElementById('uatYearSelect');
                        const secEl = document.getElementById('uatSecInput');
                        const advEl = document.getElementById('uatAdvisorSelect');
                        if (deptEl && m.department) {
                            const matchOpt = Array.from(deptEl.options).find(o => o.value.toUpperCase() === m.department.toUpperCase());
                            if (matchOpt) deptEl.value = matchOpt.value;
                        }
                        if (yearEl && m.year) {
                            const matchYr = Array.from(yearEl.options).find(o => o.value.toUpperCase() === m.year.toUpperCase());
                            if (matchYr) yearEl.value = matchYr.value;
                        }
                        if (secEl && m.sectionCode) {
                            secEl.value = m.sectionCode.toUpperCase();
                        }
                        if (advEl && m.classAdvisor) {
                            const normName = s => String(s || '').toLowerCase().replace(/^(dr|ms|mr|mrs)\.?\s*/i, '').replace(/[.\s]+/g, '');
                            const targetNorm = normName(m.classAdvisor);
                            const lastTok = m.classAdvisor.toLowerCase().trim().split(/[\s.]+/).pop();
                            const matchAdv = Array.from(advEl.options).find(o => {
                                const oNorm = normName(o.text);
                                return (targetNorm && (oNorm.includes(targetNorm) || targetNorm.includes(oNorm)))
                                    || (lastTok && lastTok.length >= 3 && o.text.toLowerCase().includes(lastTok));
                            });
                            if (matchAdv) advEl.value = matchAdv.value;
                        }
                    }
                    window.updateUploadAssignSectionBadge();

                    if (statusEl) {
                        statusEl.className = 'small mt-2 text-success fw-semibold';
                        statusEl.innerHTML = `<i class="fa-solid fa-circle-check me-1"></i>${modeNote || 'File extracted successfully! Select Class, Year, Section, and Class Advisor below.'}`;
                    }
                } catch (err) {
                    console.error('Upload & Extract error:', err);
                    clearUatPreviewAndDetails();
                    if (event?.target) event.target.value = '';
                    const errMsg = (err && err.message) ? err.message : _INVALID_TT_FILE_MSG;
                    if (statusEl) {
                        statusEl.className = 'small mt-2 text-danger fw-semibold';
                        statusEl.innerHTML = `<i class="fa-solid fa-triangle-exclamation me-1"></i>${errMsg}`;
                    }
                    showToast('Invalid Timetable File', errMsg, 'danger');
                    alert(errMsg);
                }
            };

            window.assignUploadedClassTimetable = async function () {
                const dept = (document.getElementById('uatDeptSelect')?.value || '').trim();
                const year = (document.getElementById('uatYearSelect')?.value || '').trim();
                const semester = parseInt(document.getElementById('uatSemSelect')?.value || '3', 10);
                const secCode = (document.getElementById('uatSecInput')?.value || '').trim().toUpperCase();
                const advisorSel = document.getElementById('uatAdvisorSelect');
                const advisorVal = advisorSel ? advisorSel.value : '';
                const advisorLabel = (advisorSel && advisorSel.selectedIndex > 0) ? advisorSel.options[advisorSel.selectedIndex].text : '';
                const alertEl = document.getElementById('uatAssignAlert');

                if (!dept || !year || !secCode) {
                    alert('Please select Class/Department, Year, and Section.');
                    return;
                }

                const fullSectionName = `${year} ${dept} ${secCode}`;
                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                const grid = {};
                days.forEach(day => {
                    grid[day] = {};
                    for (let p = 1; p <= 7; p++) {
                        const el = document.getElementById(`uat_${day}_P${p}`);
                        grid[day][`P${p}`] = el ? el.value.trim() : '';
                    }
                });

                try {
                    const res = await apiFetch('/api/timetable/assign-class', {
                        method: 'POST',
                        body: JSON.stringify({
                            department: dept,
                            year: year,
                            semester: semester,
                            sectionCode: secCode,
                            sectionName: fullSectionName,
                            classAdvisor: advisorVal,
                            grid: grid
                        })
                    });
                    const data = await res.json();
                    if (!res.ok) {
                        if (res.status === 409) {
                            showToast('Faculty Already Assigned', data.error || 'Selected faculty is already assigned to another class.', 'danger');
                        }
                        throw new Error(data.error || 'Failed to assign timetable.');
                    }
                    if (typeof window.invalidateTtSuggestionCatalog === 'function') window.invalidateTtSuggestionCatalog(true);

                    // Sync local storage & UI state so grid reflects assigned timetable immediately
                    const builtData = {
                        advisor: data.classAdvisor || advisorLabel || '',
                        tutors: '',
                        metadata: { batch: '2024', year: year, semester: String(semester) },
                        headers: {},
                        grid: grid
                    };
                    localStorage.setItem(`sece_tt_built_${fullSectionName}`, JSON.stringify(builtData));
                    localStorage.removeItem('class_tt_' + fullSectionName);

                    if (typeof activeSections !== 'undefined' && Array.isArray(activeSections)) {
                        if (!activeSections.some(s => s.name === fullSectionName)) {
                            activeSections.push({ dept: dept, name: fullSectionName, classroom: 'SF 04', capacity: 60 });
                            if (typeof saveSections === 'function') saveSections();
                        }
                    }
                    if (advisorVal && Array.isArray(window.staffDirectory)) {
                        window.staffDirectory.forEach(s => {
                            if (s.classAdvisorFor === fullSectionName) s.classAdvisorFor = '';
                            const uname = buildGeneratedUsername('FACULTY', s.name);
                            if (uname === advisorVal || s.name === advisorVal) s.classAdvisorFor = fullSectionName;
                        });
                        if (typeof saveStaffDirectory === 'function') saveStaffDirectory();
                    }

                    timetableData = loadSavedTimetable();
                    currentDept = dept;
                    currentSection = fullSectionName;
                    if (typeof populateSectionSelects === 'function') populateSectionSelects();
                    if (typeof loadTimetableData === 'function') await loadTimetableData();
                    if (typeof window.syncFacultyPersonalTtFromBackend === 'function') {
                        await window.syncFacultyPersonalTtFromBackend();
                        if (typeof window.renderFacultyPersonalTT === 'function') window.renderFacultyPersonalTT();
                    }
                    if (typeof renderTimetableGrid === 'function') renderTimetableGrid();
                    if (typeof renderCourseRefTable === 'function') renderCourseRefTable();

                    if (alertEl) {
                        alertEl.className = 'alert alert-success small py-2 mt-2 mb-0';
                        alertEl.innerText = data.message || `Timetable assigned to ${fullSectionName}!`;
                    }
                    showToast('Class Timetable Assigned', `Timetable assigned to ${fullSectionName}${data.classAdvisor ? ` (Advisor: ${data.classAdvisor})` : ''}.`);
                } catch (err) {
                    if (alertEl) {
                        alertEl.className = 'alert alert-danger small py-2 mt-2 mb-0';
                        alertEl.innerText = 'Error: ' + err.message;
                    }
                }
            };

            // =========================================================================
            // ADMIN FEATURE: VIEW UPDATED STUDENT TIMETABLE (Year / Section / Class / Dept)
            // =========================================================================
            function _parseVstSectionMeta(secObj) {
                const name = String(secObj.sectionName || '').trim();
                const parts = name.split(/\s+/);
                const romanMap = { '1': 'I', '2': 'II', '3': 'III', '4': 'IV' };
                let year = '';
                if (secObj.year && romanMap[String(secObj.year)]) year = romanMap[String(secObj.year)];
                else if (parts[0] && /^(I|II|III|IV)$/i.test(parts[0])) year = parts[0].toUpperCase();
                else if (secObj.semester) year = romanMap[String(Math.ceil(secObj.semester / 2))] || 'II';
                else year = 'II';

                const dept = (secObj.course && secObj.course.department && secObj.course.department.code)
                    || (parts.length >= 2 ? parts[1].toUpperCase() : 'CSE');
                const classCode = (secObj.course && (secObj.course.code || secObj.course.name)) || ('BTECH-' + dept);
                const secCode = secObj.sectionIdentifier
                    || (parts.length >= 3 ? parts.slice(2).join(' ').toUpperCase() : name);

                return { id: secObj.id, name, year, dept: dept.toUpperCase(), classCode, secCode };
            }

            window.openAdminViewStudentTtModal = async function () {
                const alertEl = document.getElementById('vstAlert');
                const metaBar = document.getElementById('vstMetaBar');
                if (alertEl) alertEl.classList.add('d-none');
                if (metaBar) metaBar.innerHTML = '<span class="text-muted">Loading classes and sections...</span>';

                let sections = [];
                try {
                    const res = await apiFetch('/api/sections');
                    if (res && res.ok) sections = await res.json();
                } catch (e) {
                    console.warn('Could not load sections for View Student TT:', e);
                }

                const normalized = Array.isArray(sections)
                    ? sections.map(_parseVstSectionMeta).filter(s => s.name && !/^\d+\s+CSE\s+II\s+CSE/i.test(s.name))
                    : [];
                window._vstSectionsCache = normalized;

                const deptSel = document.getElementById('vstDeptSelect');
                if (deptSel) {
                    const depts = new Set(['CSE', 'IT', 'AI&DS', 'AI&ML', 'ECE']);
                    normalized.forEach(s => { if (s.dept) depts.add(s.dept); });
                    const prev = deptSel.value;
                    deptSel.innerHTML = Array.from(depts).sort().map(d => `<option value="${d}">${d}</option>`).join('');
                    if (prev && depts.has(prev)) deptSel.value = prev;
                    else if (depts.has('CSE')) deptSel.value = 'CSE';
                }

                window.onVstFilterChange('init');
            };

            window.onVstFilterChange = function () {
                const dept = (document.getElementById('vstDeptSelect')?.value || 'CSE').toUpperCase();
                const year = (document.getElementById('vstYearSelect')?.value || 'II').toUpperCase();
                const classSel = document.getElementById('vstClassSelect');
                const secSel = document.getElementById('vstSectionSelect');
                const allSecs = Array.isArray(window._vstSectionsCache) ? window._vstSectionsCache : [];

                const byDeptYear = allSecs.filter(s => s.dept === dept && s.year === year);

                if (classSel) {
                    const prevClass = classSel.value;
                    const classes = new Set(byDeptYear.map(s => s.classCode).filter(Boolean));
                    if (classes.size === 0) classes.add('BTECH-' + dept);
                    classSel.innerHTML = '<option value="">All Classes</option>' +
                        Array.from(classes).sort().map(c => `<option value="${c}">${c}</option>`).join('');
                    if (prevClass && classes.has(prevClass)) classSel.value = prevClass;
                }

                const selectedClass = classSel ? classSel.value : '';
                const matching = byDeptYear.filter(s => !selectedClass || s.classCode === selectedClass);

                if (secSel) {
                    const prevSec = secSel.value;
                    const secMap = new Map();
                    matching.forEach(s => secMap.set(s.secCode, s));
                    if (secMap.size === 0) {
                        ['A', 'B', 'C'].forEach(l => secMap.set(l, { id: null, name: `${year} ${dept} ${l}`, year, dept, classCode: selectedClass || `BTECH-${dept}`, secCode: l }));
                    }
                    secSel.innerHTML = Array.from(secMap.entries())
                        .sort((a, b) => a[0].localeCompare(b[0]))
                        .map(([code, obj]) => `<option value="${code}" data-sec-id="${obj.id || ''}" data-sec-name="${obj.name}">${code} (${obj.name})</option>`)
                        .join('');
                    if (prevSec && secMap.has(prevSec)) secSel.value = prevSec;
                }

                window.loadAdminViewStudentTt();
            };

            window.loadAdminViewStudentTt = async function () {
                const dept = (document.getElementById('vstDeptSelect')?.value || 'CSE').toUpperCase();
                const year = (document.getElementById('vstYearSelect')?.value || 'II').toUpperCase();
                const secSel = document.getElementById('vstSectionSelect');
                const opt = secSel && secSel.selectedIndex >= 0 ? secSel.options[secSel.selectedIndex] : null;
                const secCode = secSel ? secSel.value : 'A';
                const secId = opt?.dataset?.secId || '';
                const targetName = opt?.dataset?.secName || `${year} ${dept} ${secCode}`;

                const tbody = document.getElementById('vstGridBody');
                const refBody = document.getElementById('vstRefBody');
                const metaBar = document.getElementById('vstMetaBar');
                const alertEl = document.getElementById('vstAlert');
                if (!tbody) return;
                if (alertEl) alertEl.classList.add('d-none');
                tbody.innerHTML = '<tr><td colspan="11" class="text-center text-muted py-4"><span class="spinner-border spinner-border-sm me-2"></span>Loading updated timetable...</td></tr>';

                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                const grid = {};
                days.forEach(d => { grid[d] = Array.from({ length: 7 }, () => ({ sub: 'FREE', code: '', faculty: '', venue: '', cat: 'cat-theory' })); });

                const selectedSem = document.getElementById('vstSemSelect')?.value || '';
                const semQuery = selectedSem ? `?semester=${encodeURIComponent(selectedSem)}` : '';

                let loadedCount = 0;
                let sourceLabel = 'Database';

                if (secId) {
                    try {
                        const res = await apiFetch(`/api/timetable/section/${secId}${semQuery}`);
                        if (res && res.ok) {
                            const entries = await res.json();
                            if (Array.isArray(entries) && entries.length > 0) {
                                entries.forEach(e => {
                                    const day = e.day;
                                    const pIdx = (e.slotNumber || 1) - 1;
                                    if (grid[day] && pIdx >= 0 && pIdx < 7) {
                                        const sub = e.subjectName || e.subjectCode || 'FREE';
                                        const low = sub.toLowerCase();
                                        const cat = (e.subjectType === 'LAB' || e.subjectType === 'PROJECT' || low.includes('lab') || low.includes('practical') || low.includes('project'))
                                            ? 'cat-lab' : (low === 'alt' ? 'cat-alt' : 'cat-theory');
                                        grid[day][pIdx] = {
                                            sub,
                                            code: e.subjectCode || '',
                                            faculty: e.teacherName || '-',
                                            venue: e.roomNumber || e.labName || 'TBA',
                                            cat
                                        };
                                        loadedCount++;
                                    }
                                });
                            }
                        }
                    } catch (err) {
                        console.warn('Error loading section timetable for Admin view:', err);
                    }
                }

                if (loadedCount === 0 && !selectedSem) {
                    const localBuilt = localStorage.getItem(`sece_tt_built_${targetName}`);
                    if (localBuilt) {
                        try {
                            const parsed = JSON.parse(localBuilt);
                            if (parsed && parsed.grid) {
                                days.forEach(day => {
                                    for (let p = 1; p <= 7; p++) {
                                        const val = (parsed.grid[day] && parsed.grid[day][`P${p}`]) || '';
                                        if (val && val.toUpperCase() !== 'FREE') {
                                            const parts = val.split(',').map(s => s.trim());
                                            const sub = parts[0] || 'FREE';
                                            const low = sub.toLowerCase();
                                            const cat = (low.includes('lab') || low.includes('practical') || low.includes('project')) ? 'cat-lab' : (low === 'alt' ? 'cat-alt' : 'cat-theory');
                                            grid[day][p - 1] = { sub, code: '', faculty: parts[1] || '-', venue: parts[2] || 'TBA', cat };
                                            loadedCount++;
                                        }
                                    }
                                });
                                sourceLabel = 'Local Builder';
                            }
                        } catch (_) { }
                    }
                }

                const semLabel = selectedSem ? `Sem ${selectedSem}` : 'Active Sem';
                if (metaBar) {
                    metaBar.innerHTML = `<span><i class="fa-solid fa-graduation-cap me-1"></i>Section: <strong class="text-white">${targetName}</strong> <span class="badge bg-info text-dark ms-1">${semLabel}</span></span>
            <span><span class="badge ${loadedCount > 0 ? 'bg-success' : 'bg-secondary'}">${loadedCount} periods loaded (${sourceLabel})</span></span>`;
                }
                if (loadedCount === 0 && alertEl) {
                    alertEl.className = 'alert alert-warning small py-2 mb-2';
                    alertEl.innerHTML = `<i class="fa-solid fa-circle-info me-1"></i>No timetable has been saved yet for <strong>${targetName} (${semLabel})</strong>. Upload or build one using <strong>Upload &amp; Assign Class TT</strong>.`;
                }

                const esc = v => String(v || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
                const renderVstCell = c => {
                    if (!c || !c.sub || c.sub.toUpperCase() === 'FREE') {
                        return `<td class="cat-theory text-muted"><span class="slot-badge text-secondary">FREE</span></td>`;
                    }
                    return `<td class="${c.cat || 'cat-theory'}">
            <span class="slot-badge">${esc(c.sub)}</span>
            <span class="slot-subtext">${esc(c.faculty)}</span>
            <span class="slot-venue">${esc(c.venue)}</span>
        </td>`;
                };

                tbody.innerHTML = days.map(day => {
                    const p = grid[day];
                    const tea = day === 'Monday'
                        ? `<td class="tt-break-cell align-middle" rowspan="6">T<br/>E<br/>A<br/><br/>B<br/>R<br/>E<br/>A<br/>K<br/><div style="font-size:0.55rem;line-height:1.1;margin-top:8px;">10.40<br/>-<br/>11.00</div></td>`
                        : '';
                    const lunch = day === 'Monday'
                        ? `<td class="tt-break-cell align-middle" rowspan="6">L<br/>U<br/>N<br/>C<br/>H<br/><br/>B<br/>R<br/>E<br/>A<br/>K<br/><div style="font-size:0.55rem;line-height:1.1;margin-top:8px;">01.00<br/>-<br/>01.40</div></td>`
                        : '';
                    return `<tr>
            <td class="fw-bold bg-dark text-info text-center align-middle" style="font-size:0.8rem">${day}</td>
            ${renderVstCell(p[0])}
            ${renderVstCell(p[1])}
            ${tea}
            ${renderVstCell(p[2])}
            ${renderVstCell(p[3])}
            ${lunch}
            ${renderVstCell(p[4])}
            <td class="align-middle cat-theory"><div class="text-secondary" style="font-size:0.7rem">-</div></td>
            ${renderVstCell(p[5])}
            ${renderVstCell(p[6])}
        </tr>`;
                }).join('');

                if (refBody) {
                    const refMap = new Map();
                    days.forEach(day => grid[day].forEach(c => {
                        if (!c.sub || c.sub.toUpperCase() === 'FREE') return;
                        const key = `${c.sub.toLowerCase()}|${(c.venue || '').toLowerCase()}`;
                        if (!refMap.has(key)) refMap.set(key, { ...c, count: 1 });
                        else refMap.get(key).count++;
                    }));
                    refBody.innerHTML = refMap.size > 0
                        ? Array.from(refMap.values()).map(r => `<tr>
                <td class="fw-bold text-info">${esc(r.sub)}</td>
                <td>${esc(r.code || '-')}</td>
                <td>${esc(r.faculty || '-')}</td>
                <td><span class="badge bg-secondary">${esc(r.venue || '-')}</span></td>
                <td>${r.count}</td>
            </tr>`).join('')
                        : '<tr><td colspan="5" class="text-center text-muted py-2">No courses assigned.</td></tr>';
                }
            };

            // =========================================================================
            // CLASS ADVISOR: SEMESTER CHANGES & CLASS-ISOLATED PDF / IMAGE PUBLISHING
            // =========================================================================
            window.toggleCaSelectAllStudents = function (checked) {
                document.querySelectorAll('.ca-student-chk').forEach(chk => { chk.checked = !!checked; });
                window.updateCaSelectedCount();
            };

            window.selectSem8CompletedStudents = function () {
                const alertBox = document.getElementById('caSemChangeAlert');
                const chks = Array.from(document.querySelectorAll('.ca-student-chk'));
                let matched = 0;
                chks.forEach(chk => {
                    const isSem8 = chk.dataset.sem8Completed === 'true' || Number(chk.dataset.sem) === 8;
                    chk.checked = isSem8;
                    if (isSem8) matched++;
                });
                window.updateCaSelectedCount();
                if (alertBox) {
                    if (matched > 0) {
                        alertBox.className = 'alert alert-info small py-2 mt-2 mb-0';
                        alertBox.innerText = `Selected ${matched} student(s) on Semester 8 / Sem 8 Completed. Click "Delete Selected (DB & Website Access)" to permanently remove them.`;
                    } else {
                        alertBox.className = 'alert alert-warning small py-2 mt-2 mb-0';
                        alertBox.innerText = 'No students in this class are on Semester 8 yet. Select students and choose "Semester 8 (Completed / Passed Out)" or check rows manually.';
                    }
                }
            };

            window.deleteSelectedClassAdvisorStudents = async function () {
                const section = window._caCurrentSection;
                const faculty = window._caCurrentFaculty;
                const alertBox = document.getElementById('caSemChangeAlert');
                const checkedEls = Array.from(document.querySelectorAll('.ca-student-chk:checked'));
                const selectedIds = checkedEls.map(c => Number(c.value)).filter(Boolean);

                if (selectedIds.length === 0) {
                    if (alertBox) {
                        alertBox.className = 'alert alert-warning small py-2 mt-2 mb-0';
                        alertBox.innerText = 'Please select at least one student (or click "Select Sem 8 Completed") before deleting.';
                    }
                    return;
                }

                const previewNames = checkedEls.slice(0, 5)
                    .map(c => `${c.dataset.roll || ''} ${c.dataset.name || ''}`.trim())
                    .filter(Boolean)
                    .join(', ');
                const extraCount = checkedEls.length > 5 ? ` (+${checkedEls.length - 5} more)` : '';
                const confirmed = confirm(
                    `Permanently delete ${selectedIds.length} selected student(s) (${previewNames}${extraCount}) from BOTH the database and website login access?\n\nThis action cannot be undone.`
                );
                if (!confirmed) return;

                try {
                    const res = await apiFetch('/api/students/bulk-delete', {
                        method: 'POST',
                        body: JSON.stringify({ studentIds: selectedIds })
                    });
                    const data = await res.json().catch(() => ({}));
                    if (!res.ok) throw new Error(data.error || 'Failed to delete selected students.');

                    showToast('Students Removed', data.message || `Deleted ${data.deletedCount || selectedIds.length} student(s) from database and website access.`);
                    if (section && faculty) {
                        await window.renderClassAdvisorStudents(section, faculty);
                        const postAlert = document.getElementById('caSemChangeAlert');
                        if (postAlert) {
                            postAlert.className = 'alert alert-success small py-2 mt-2 mb-0';
                            postAlert.innerText = data.message || `Deleted ${data.deletedCount || selectedIds.length} selected student(s) from database and website login access.`;
                        }
                    }
                    if (typeof window.renderStudentsRoster === 'function') await window.renderStudentsRoster();
                    if (typeof loadRecentStudents === 'function') await loadRecentStudents();
                    if (typeof window.renderCredentialsList === 'function') window.renderCredentialsList();
                } catch (err) {
                    if (alertBox) {
                        alertBox.className = 'alert alert-danger small py-2 mt-2 mb-0';
                        alertBox.innerText = 'Error: ' + err.message;
                    }
                }
            };

            window.updateCaSelectedCount = function () {
                const chks = Array.from(document.querySelectorAll('.ca-student-chk'));
                const selected = chks.filter(c => c.checked).length;
                const badge = document.getElementById('caSelectedCountBadge');
                if (badge) badge.innerText = `${selected} selected`;
                const allChk = document.getElementById('caSelectAllChk');
                if (allChk && chks.length > 0) allChk.checked = selected === chks.length;
            };

            window.applyClassAdvisorSemChanges = async function () {
                const section = window._caCurrentSection;
                const faculty = window._caCurrentFaculty;
                const alertBox = document.getElementById('caSemChangeAlert');
                const selectedIds = Array.from(document.querySelectorAll('.ca-student-chk:checked'))
                    .map(c => Number(c.value))
                    .filter(Boolean);

                if (selectedIds.length === 0) {
                    if (alertBox) {
                        alertBox.className = 'alert alert-warning small py-2 mt-2 mb-0';
                        alertBox.innerText = 'Please select at least one enrolled student using the checkboxes below.';
                    }
                    return;
                }

                const rawSemVal = String(document.getElementById('caTargetSemSelect')?.value || '4');
                const completedSem8 = rawSemVal === '8-completed';
                const newSemester = completedSem8 ? 8 : (Number(rawSemVal) || 4);
                let note = String(document.getElementById('caSemChangeNote')?.value || '').trim();
                if (completedSem8 && !note) note = 'Sem 8 Completed';

                try {
                    const res = await apiFetch('/api/students/bulk-semester', {
                        method: 'POST',
                        body: JSON.stringify({ studentIds: selectedIds, newSemester, completedSem8, note })
                    });
                    const data = await res.json().catch(() => ({}));
                    if (!res.ok) throw new Error(data.error || 'Failed to update semester.');

                    const msgLabel = completedSem8 ? 'Semester 8 (Completed)' : `Semester ${newSemester}`;
                    showToast('Semester Changes Marked', `Updated ${data.updatedCount || selectedIds.length} student(s) to ${msgLabel}.`);
                    if (section && faculty) {
                        await window.renderClassAdvisorStudents(section, faculty);
                        const postAlert = document.getElementById('caSemChangeAlert');
                        if (postAlert) {
                            postAlert.className = 'alert alert-success small py-2 mt-2 mb-0';
                            postAlert.innerText = `Marked ${msgLabel} for ${data.updatedCount || selectedIds.length} selected student(s).`;
                        }
                    }
                } catch (err) {
                    if (alertBox) {
                        alertBox.className = 'alert alert-danger small py-2 mt-2 mb-0';
                        alertBox.innerText = 'Error: ' + err.message;
                    }
                }
            };

            function _renderClassDocsList(docs, canDelete, sectionLabel, listElId, viewScope) {
                const countId = listElId ? listElId.replace(/_list$/, '_count') : '';
                const countEl = countId ? document.getElementById(countId) : null;
                if (countEl) countEl.textContent = String(Array.isArray(docs) ? docs.length : 0);

                const delAllBtnId = listElId ? listElId.replace(/_list$/, '_delAllBtn') : '';
                const delAllBtn = delAllBtnId ? document.getElementById(delAllBtnId) : null;
                if (delAllBtn) {
                    const showDelAll = Boolean(canDelete && viewScope !== 'ALL' && Array.isArray(docs) && docs.length > 0);
                    delAllBtn.classList.toggle('d-none', !showDelAll);
                }

                if (!Array.isArray(docs) || docs.length === 0) {
                    return `<div class="text-muted small py-2">${viewScope === 'ALL' ? 'No PDF or image files published across any class yet.' : `No PDF or image files published for ${sectionLabel || 'this class'} yet.`}</div>`;
                }
                const prefixFromList = listElId ? listElId.replace(/_list$/, '') : '';
                const listState = prefixFromList && window._publishWidgetState ? window._publishWidgetState[prefixFromList] : null;
                const effRoleNow = (typeof getEffectiveRole === 'function'
                    ? getEffectiveRole()
                    : (typeof currentUserRole !== 'undefined' ? currentUserRole : localStorage.getItem('user_role')) || '').toUpperCase();
                const isAdminNow = Boolean(listState ? listState.isAdminView : (effRoleNow === 'ADMIN' || window.location.pathname.includes('/admin')));
                const esc = v => String(v || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
                const escJs = v => String(v || '').replace(/\\/g, '\\\\').replace(/'/g, "\\'");
                const targetListArg = listElId ? `'${escJs(listElId)}'` : 'null';
                return `<div class="list-group list-group-flush">${docs.map(d => {
                    const isPdf = String(d.contentType || '').includes('pdf') || String(d.fileName || '').toLowerCase().endsWith('.pdf');
                    const isBroadcastDoc = String(d.sectionName || '').trim().toUpperCase() === 'ALL CLASSES';
                    const icon = isPdf ? '<i class="fa-solid fa-file-pdf text-danger me-2 fs-5"></i>' : '<i class="fa-solid fa-file-image text-info me-2 fs-5"></i>';
                    const dateStr = d.createdAt ? String(d.createdAt).replace('T', ' ').slice(0, 16) : '';
                    const secBadge = isBroadcastDoc
                        ? '<span class="badge bg-warning text-dark ms-2">All Classes</span>'
                        : `<span class="badge bg-secondary ms-2">${esc(d.sectionName)}</span>`;
                    const allowDel = Boolean(canDelete && (!isBroadcastDoc || isAdminNow));
                    return `<div class="list-group-item bg-dark text-white border-secondary d-flex flex-wrap justify-content-between align-items-center gap-2">
            <div>
                <div class="d-flex align-items-center">${icon}<strong>${esc(d.title)}</strong> ${secBadge}</div>
                <div class="small text-muted">${esc(d.fileName)}${d.note ? ' &bull; ' + esc(d.note) : ''}${d.publishedBy ? ' &bull; Sent by <span class="text-info">' + esc(d.publishedBy) + '</span>' : ''}${dateStr ? ' &bull; ' + dateStr : ''}</div>
            </div>
            <div class="d-flex align-items-center gap-1">
                <button type="button" class="btn btn-sm btn-outline-info py-0 px-2" onclick="window.previewClassDocument(${d.id}, '${escJs(d.title)}', '${escJs(d.contentType)}', '${escJs(d.fileName)}')">
                    <i class="fa-solid fa-eye me-1"></i> View
                </button>
                <button type="button" class="btn btn-sm btn-outline-success py-0 px-2" onclick="window.downloadClassDocument(${d.id}, '${escJs(d.fileName)}')">
                    <i class="fa-solid fa-download me-1"></i> Download
                </button>
                ${allowDel ? `<button type="button" class="btn btn-sm btn-danger py-0 px-2" onclick="window.deleteClassAdvisorDocument(${d.id}, '${escJs(d.sectionName)}', ${targetListArg})" title="Delete previously published file"><i class="fa-solid fa-trash me-1"></i> Delete</button>` : ''}
            </div>
        </div>`;
                }).join('')}</div>`;
            }

            window._publishWidgetState = window._publishWidgetState || {};

            function _romanYearFromVal(yearVal, semVal, fallback) {
                const toRoman = { '1': 'I', '2': 'II', '3': 'III', '4': 'IV', 'I': 'I', 'II': 'II', 'III': 'III', 'IV': 'IV' };
                if (yearVal !== null && yearVal !== undefined && String(yearVal).trim() !== '') {
                    const y = toRoman[String(yearVal).trim().toUpperCase()];
                    if (y) return y;
                }
                if (semVal !== null && semVal !== undefined && !isNaN(Number(semVal))) {
                    const sem = parseInt(semVal, 10);
                    if (sem >= 1 && sem <= 8) return toRoman[String(Math.ceil(sem / 2))] || 'II';
                }
                return fallback || 'II';
            }

            function _parseSectionToClassSelectors(rawSection) {
                const clean = String(rawSection || '').trim().replace(/\s+/g, ' ');
                const m = clean.match(/^(I|II|III|IV|[1-4])\s+([A-Za-z&.-]+)\s+([A-Za-z0-9]+)$/i);
                if (m) {
                    return {
                        cls: '',
                        year: _romanYearFromVal(m[1], null, 'II'),
                        dept: m[2].toUpperCase(),
                        sec: m[3].toUpperCase()
                    };
                }
                return { cls: '', year: '', dept: '', sec: '' };
            }

            async function _fetchLiveAcademicCatalogForPublish() {
                const records = [];
                const seenSec = new Set();
                const standaloneDepts = new Set();
                const yearOrder = { 'I': 1, 'II': 2, 'III': 3, 'IV': 4 };

                const addRecord = (cls, dept, year, sec, sectionName) => {
                    const cleanSecName = String(sectionName || '').trim().replace(/\s+/g, ' ');
                    if (!cleanSecName || /^\d+\s+CSE\s+II\s+CSE/i.test(cleanSecName)) return;
                    const key = cleanSecName.toUpperCase();
                    if (seenSec.has(key)) return;
                    seenSec.add(key);

                    const parsed = _parseSectionToClassSelectors(cleanSecName);
                    const finalDept = String(dept || parsed.dept || '').trim().toUpperCase();
                    const finalYear = _romanYearFromVal(year, null, parsed.year);
                    const finalSec = String(sec || parsed.sec || cleanSecName).trim().toUpperCase();
                    const finalCls = String(cls || (finalDept ? `BTECH-${finalDept}` : '')).trim();
                    records.push({ cls: finalCls, dept: finalDept, year: finalYear, sec: finalSec, sectionName: cleanSecName });
                };

                if (typeof apiFetch === 'function' && localStorage.getItem('jwt_token')) {
                    const [secRes, deptRes, stuRes] = await Promise.all([
                        apiFetch('/api/sections').catch(() => null),
                        apiFetch('/api/departments').catch(() => null),
                        apiFetch('/api/students').catch(() => null)
                    ]);

                    if (deptRes && deptRes.ok) {
                        const dList = await deptRes.json().catch(() => []);
                        (Array.isArray(dList) ? dList : []).forEach(d => {
                            const code = String(d.code || d.name || '').trim().toUpperCase();
                            if (code) standaloneDepts.add(code);
                        });
                    }

                    if (secRes && secRes.ok) {
                        const sList = await secRes.json().catch(() => []);
                        (Array.isArray(sList) ? sList : []).forEach(s => {
                            const secName = String(s.sectionName || '').trim();
                            const parsed = _parseSectionToClassSelectors(secName);
                            const deptCode = s.course?.department?.code || s.course?.department?.name || parsed.dept;
                            const yr = _romanYearFromVal(s.year, s.semester, parsed.year);
                            const cls = s.course?.code || s.course?.name || (deptCode ? `BTECH-${deptCode}` : '');
                            const secId = s.sectionIdentifier || parsed.sec;
                            addRecord(cls, deptCode, yr, secId, secName);
                        });
                    }

                    if (stuRes && stuRes.ok) {
                        const stList = await stuRes.json().catch(() => []);
                        (Array.isArray(stList) ? stList : []).forEach(st => {
                            const secName = st.section?.sectionName || '';
                            const deptCode = st.department?.code || st.department?.name || '';
                            const cls = st.course?.code || st.course?.name || (deptCode ? `BTECH-${deptCode}` : '');
                            const yr = _romanYearFromVal(null, st.semester, '');
                            addRecord(cls, deptCode, yr, '', secName);
                        });
                    }
                }

                records.sort((a, b) =>
                    (yearOrder[a.year] || 9) - (yearOrder[b.year] || 9)
                    || a.dept.localeCompare(b.dept)
                    || a.sec.localeCompare(b.sec)
                );
                return { records, standaloneDepts: Array.from(standaloneDepts).sort() };
            }

            window._syncPublishDropdownOptions = function (prefix, changedField) {
                const state = window._publishWidgetState && window._publishWidgetState[prefix];
                if (!state) return;
                const esc = v => String(v || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
                const rows = state.dbCatalog?.records || [];
                const extraDepts = state.dbCatalog?.standaloneDepts || [];

                const clsEl = document.getElementById(`${prefix}_cls`);
                const deptEl = document.getElementById(`${prefix}_dept`);
                const yearEl = document.getElementById(`${prefix}_year`);
                const secEl = document.getElementById(`${prefix}_sec`);
                if (!clsEl || !deptEl || !yearEl || !secEl) return;

                let selCls = clsEl.value;
                let selDept = deptEl.value;
                let selYear = yearEl.value;
                let selSec = secEl.value;

                // All unique values stored in DB
                const allClasses = [...new Set(rows.map(r => r.cls).filter(Boolean))];
                if (!allClasses.includes(selCls)) selCls = allClasses[0] || '';

                if (changedField === 'cls' && selCls) {
                    const clsRows = rows.filter(r => r.cls === selCls);
                    if (clsRows.length) {
                        if (!clsRows.some(r => r.dept === selDept)) selDept = clsRows[0].dept;
                        if (!clsRows.some(r => r.dept === selDept && r.year === selYear)) {
                            const match = clsRows.find(r => r.dept === selDept) || clsRows[0];
                            selYear = match.year;
                        }
                    }
                }

                const deptsPool = [...new Set([...rows.map(r => r.dept), ...extraDepts].filter(Boolean))].sort();
                if (!deptsPool.includes(selDept)) selDept = deptsPool[0] || '';

                if (changedField === 'dept' && selDept) {
                    const deptRows = rows.filter(r => r.dept === selDept);
                    if (deptRows.length) {
                        if (!deptRows.some(r => r.cls === selCls)) selCls = deptRows[0].cls;
                        if (!deptRows.some(r => r.year === selYear)) selYear = deptRows[0].year;
                    }
                }

                const yearOrder = { 'I': 1, 'II': 2, 'III': 3, 'IV': 4 };
                const deptFiltered = rows.filter(r => (!selDept || r.dept === selDept));
                const yearsPool = [...new Set((deptFiltered.length ? deptFiltered : rows).map(r => r.year).filter(Boolean))]
                    .sort((a, b) => (yearOrder[a] || 9) - (yearOrder[b] || 9));
                if (!yearsPool.includes(selYear)) selYear = yearsPool[0] || '';

                const secFiltered = rows.filter(r =>
                    (!selDept || r.dept === selDept) &&
                    (!selYear || r.year === selYear) &&
                    (!selCls || r.cls === selCls || !rows.some(x => x.cls === selCls && x.dept === selDept))
                );
                const secsPool = [...new Set((secFiltered.length ? secFiltered : deptFiltered).map(r => r.sec).filter(Boolean))].sort();
                if (!secsPool.includes(selSec)) selSec = secsPool[0] || '';

                clsEl.innerHTML = allClasses.length
                    ? allClasses.map(c => `<option value="${esc(c)}" ${c === selCls ? 'selected' : ''}>${esc(c)}</option>`).join('')
                    : '<option value="">No Class in DB</option>';
                deptEl.innerHTML = deptsPool.length
                    ? deptsPool.map(d => `<option value="${esc(d)}" ${d === selDept ? 'selected' : ''}>${esc(d)}</option>`).join('')
                    : '<option value="">No Dept in DB</option>';
                yearEl.innerHTML = yearsPool.length
                    ? yearsPool.map(y => `<option value="${esc(y)}" ${y === selYear ? 'selected' : ''}>${esc(y)} Year</option>`).join('')
                    : '<option value="">No Year in DB</option>';
                secEl.innerHTML = secsPool.length
                    ? secsPool.map(s => `<option value="${esc(s)}" ${s === selSec ? 'selected' : ''}>${esc(s)}</option>`).join('')
                    : '<option value="">No Section in DB</option>';
            };

            window._getPublishTargetSection = function (prefix) {
                const state = window._publishWidgetState && window._publishWidgetState[prefix];
                if (state && state.isAdminView && state.publishTargetMode === 'ALL_CLASSES') {
                    return 'ALL CLASSES';
                }
                const rows = state?.dbCatalog?.records || [];
                const cls = String(document.getElementById(`${prefix}_cls`)?.value || '').trim();
                const yr = String(document.getElementById(`${prefix}_year`)?.value || '').trim().toUpperCase();
                const dept = String(document.getElementById(`${prefix}_dept`)?.value || '').trim().toUpperCase();
                const sec = String(document.getElementById(`${prefix}_sec`)?.value || '').trim().toUpperCase();

                const exact = rows.find(r =>
                    (!yr || r.year === yr) &&
                    (!dept || r.dept === dept) &&
                    (!sec || r.sec === sec) &&
                    (!cls || r.cls === cls)
                ) || rows.find(r => (!yr || r.year === yr) && (!dept || r.dept === dept) && (!sec || r.sec === sec));
                if (exact && exact.sectionName) return exact.sectionName;
                return [yr, dept, sec].filter(Boolean).join(' ');
            };

            window.setPublishTargetMode = function (prefix, mode) {
                const state = window._publishWidgetState && window._publishWidgetState[prefix];
                if (!state || !state.isAdminView) return;
                state.publishTargetMode = mode === 'ALL_CLASSES' ? 'ALL_CLASSES' : 'CLASS';
                const isAll = state.publishTargetMode === 'ALL_CLASSES';

                const btnClass = document.getElementById(`${prefix}_targetClassBtn`);
                const btnAll = document.getElementById(`${prefix}_targetAllBtn`);
                if (btnClass) btnClass.className = `btn btn-sm ${!isAll ? 'btn-info text-dark fw-bold' : 'btn-outline-secondary'}`;
                if (btnAll) btnAll.className = `btn btn-sm ${isAll ? 'btn-warning text-dark fw-bold' : 'btn-outline-warning'}`;

                const selectorsWrap = document.getElementById(`${prefix}_selectorsWrap`);
                if (selectorsWrap) selectorsWrap.classList.toggle('opacity-50', isAll);
                ['cls', 'year', 'dept', 'sec'].forEach(f => {
                    const el = document.getElementById(`${prefix}_${f}`);
                    if (el) {
                        el.disabled = isAll;
                        el.required = !isAll;
                    }
                });

                const submitBtn = document.getElementById(`${prefix}_submitBtn`);
                if (submitBtn) {
                    submitBtn.className = `btn btn-sm ${isAll ? 'btn-warning text-dark' : 'btn-info text-dark'} fw-bold`;
                    submitBtn.innerHTML = isAll
                        ? '<i class="fa-solid fa-bullhorn me-1"></i> Publish to All Classes'
                        : '<i class="fa-solid fa-upload me-1"></i> Publish';
                }

                const headSuffix = document.getElementById(`${prefix}_headSuffix`);
                if (headSuffix) headSuffix.textContent = isAll ? '' : ' Only';

                window.onPublishClassTargetChange(prefix, null);
            };

            window.onPublishClassTargetChange = function (prefix, changedField) {
                const state = window._publishWidgetState && window._publishWidgetState[prefix];
                const isAll = Boolean(state && state.isAdminView && state.publishTargetMode === 'ALL_CLASSES');
                if (changedField && !isAll) {
                    window._syncPublishDropdownOptions(prefix, changedField);
                }
                const targetSection = window._getPublishTargetSection(prefix);
                const badgeEl = document.getElementById(`${prefix}_targetBadge`);
                const headSecEl = document.getElementById(`${prefix}_headSection`);
                if (badgeEl) {
                    if (isAll) {
                        badgeEl.className = 'badge bg-warning text-dark';
                        badgeEl.textContent = 'Visible to ALL classes (all students)';
                    } else {
                        badgeEl.className = 'badge bg-secondary';
                        badgeEl.textContent = targetSection ? `Visible only to ${targetSection} students` : 'No matching DB section';
                    }
                }
                if (headSecEl) headSecEl.textContent = isAll ? 'All Classes' : (targetSection || 'Class');
                window.loadCaPublishedDocuments?.(targetSection, `${prefix}_list`);
            };

            window.setPublishDocsViewScope = function (prefix, scope) {
                const state = window._publishWidgetState && window._publishWidgetState[prefix];
                if (!state) return;
                state.viewScope = scope === 'ALL' ? 'ALL' : 'CLASS';
                const btnClass = document.getElementById(`${prefix}_scopeClassBtn`);
                const btnAll = document.getElementById(`${prefix}_scopeAllBtn`);
                if (btnClass) btnClass.className = `btn btn-sm ${state.viewScope === 'CLASS' ? 'btn-info text-dark fw-bold' : 'btn-outline-secondary'}`;
                if (btnAll) btnAll.className = `btn btn-sm ${state.viewScope === 'ALL' ? 'btn-info text-dark fw-bold' : 'btn-outline-secondary'}`;
                const targetSection = window._getPublishTargetSection(prefix);
                window.loadCaPublishedDocuments?.(targetSection, `${prefix}_list`);
            };

            window.refreshPublishClassFilesCatalog = async function () {
                for (const prefix of ['facultyPublishDocsBody', 'caPublishWidgetMount']) {
                    const host = document.getElementById(prefix);
                    const state = window._publishWidgetState && window._publishWidgetState[prefix];
                    if (host && host.innerHTML.trim() && state && document.getElementById(`${prefix}_cls`)) {
                        const catalog = await _fetchLiveAcademicCatalogForPublish();
                        state.dbCatalog = catalog;
                        window._syncPublishDropdownOptions(prefix, null);
                        window.onPublishClassTargetChange(prefix, null);
                    }
                }
            };

            window.renderPublishClassFilesWidget = async function (containerId, initialSection, facultyObj, isAdvisorContext) {
                const host = document.getElementById(containerId);
                if (!host) return;
                const esc = v => String(v || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
                const dbCatalog = await _fetchLiveAcademicCatalogForPublish();
                const rows = dbCatalog.records || [];

                const parsedInit = _parseSectionToClassSelectors(initialSection || (typeof currentSection !== 'undefined' ? currentSection : ''));
                const matchedInit = rows.find(r =>
                    (initialSection && r.sectionName.toLowerCase() === String(initialSection).trim().toLowerCase()) ||
                    (parsedInit.year && r.year === parsedInit.year && r.dept === parsedInit.dept && r.sec === parsedInit.sec)
                ) || rows[0] || { cls: '', dept: '', year: '', sec: '', sectionName: '' };

                const effRole = (typeof getEffectiveRole === 'function'
                    ? getEffectiveRole()
                    : (typeof currentUserRole !== 'undefined' ? currentUserRole : localStorage.getItem('user_role')) || '').toUpperCase();
                const isAdminView = !isAdvisorContext && (effRole === 'ADMIN' || window.location.pathname.includes('/admin'));

                let senderDisplay = '';
                if (facultyObj) {
                    const baseName = facultyObj.displayName || facultyObj.name || `${facultyObj.firstName || ''} ${facultyObj.lastName || ''}`.trim();
                    const subj = String(facultyObj.subjectHandling || '').trim();
                    if (baseName) {
                        senderDisplay = isAdvisorContext
                            ? `${baseName} (Class Advisor${subj ? ' / ' + subj : ''})`
                            : (subj ? `${baseName} (${subj})` : baseName);
                    }
                } else if (isAdminView) {
                    senderDisplay = 'Admin';
                }

                window._publishWidgetState[containerId] = {
                    senderDisplay,
                    isAdvisorContext: Boolean(isAdvisorContext),
                    isAdminView,
                    publishTargetMode: 'CLASS',
                    dbCatalog,
                    viewScope: 'CLASS'
                };

                const adminBroadcastToggleHtml = isAdminView ? `
                    <div class="d-flex align-items-center justify-content-between flex-wrap gap-2 mb-2 p-2 rounded border border-warning bg-dark bg-opacity-50">
                        <span class="small text-warning fw-semibold">
                            <i class="fa-solid fa-bullhorn me-1"></i>Admin Publish Scope:
                        </span>
                        <div class="btn-group btn-group-sm" role="group">
                            <button type="button" id="${containerId}_targetClassBtn" class="btn btn-sm btn-info text-dark fw-bold" onclick="window.setPublishTargetMode('${containerId}', 'CLASS')">
                                <i class="fa-solid fa-users-rectangle me-1"></i>Selected Class Only
                            </button>
                            <button type="button" id="${containerId}_targetAllBtn" class="btn btn-sm btn-outline-warning" onclick="window.setPublishTargetMode('${containerId}', 'ALL_CLASSES')">
                                <i class="fa-solid fa-globe me-1"></i>Publish to All Classes
                            </button>
                        </div>
                    </div>` : '';

                const initialTarget = matchedInit.sectionName || '';
                host.innerHTML = `
            <div class="p-3 rounded border border-info bg-secondary bg-opacity-10">
                <div class="d-flex justify-content-between align-items-center mb-2 flex-wrap gap-2">
                    <h6 class="fw-bold text-info mb-0">
                        <i class="fa-solid fa-file-arrow-up me-1"></i>
                        Publish PDF / Image File for <span id="${containerId}_headSection" class="text-warning">${esc(initialTarget || 'Selected Class')}</span><span id="${containerId}_headSuffix"> Only</span>
                    </h6>
                    <div class="d-flex align-items-center gap-2 flex-wrap">
                        ${senderDisplay ? `<span class="badge bg-info text-dark">Sender: ${esc(senderDisplay)}</span>` : ''}
                        <span id="${containerId}_targetBadge" class="badge bg-secondary">${initialTarget ? `Visible only to ${esc(initialTarget)} students` : 'No classes enrolled in DB yet'}</span>
                        <button type="button" class="btn btn-sm btn-outline-light py-0 px-2" onclick="window.refreshPublishClassFilesCatalog()" title="Sync Class, Year, Dept & Section from database">
                            <i class="fa-solid fa-rotate me-1"></i> Sync DB
                        </button>
                    </div>
                </div>
                ${adminBroadcastToggleHtml}
                <form onsubmit="window.publishClassAdvisorDocument(event, '${containerId}')">
                    <div id="${containerId}_selectorsWrap" class="row g-2 mb-2">
                        <div class="col-md-3 col-6">
                            <label class="form-label small text-muted mb-1">Class (DB) *</label>
                            <select id="${containerId}_cls" class="form-select form-select-sm bg-dark text-white border-secondary" onchange="window.onPublishClassTargetChange('${containerId}', 'cls')" required></select>
                        </div>
                        <div class="col-md-3 col-6">
                            <label class="form-label small text-muted mb-1">Year (DB) *</label>
                            <select id="${containerId}_year" class="form-select form-select-sm bg-dark text-white border-secondary" onchange="window.onPublishClassTargetChange('${containerId}', 'year')" required></select>
                        </div>
                        <div class="col-md-3 col-6">
                            <label class="form-label small text-muted mb-1">Dept (DB) *</label>
                            <select id="${containerId}_dept" class="form-select form-select-sm bg-dark text-white border-secondary" onchange="window.onPublishClassTargetChange('${containerId}', 'dept')" required></select>
                        </div>
                        <div class="col-md-3 col-6">
                            <label class="form-label small text-muted mb-1">Section (DB) *</label>
                            <select id="${containerId}_sec" class="form-select form-select-sm bg-dark text-white border-secondary" onchange="window.onPublishClassTargetChange('${containerId}', 'sec')" required></select>
                        </div>
                    </div>
                    <div class="row g-2 align-items-end">
                        <div class="col-md-3">
                            <label class="form-label small text-muted mb-1">File Title *</label>
                            <input type="text" id="${containerId}_title" class="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. Unit 3 Notes / Circular" required />
                        </div>
                        <div class="col-md-4">
                            <label class="form-label small text-muted mb-1">Note / Subject / Description</label>
                            <input type="text" id="${containerId}_note" class="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Optional subject or note for students" />
                        </div>
                        <div class="col-md-3">
                            <label class="form-label small text-muted mb-1">PDF or Image File *</label>
                            <input type="file" id="${containerId}_file" accept=".pdf,.png,.jpg,.jpeg,.webp,.gif" class="form-control form-control-sm bg-dark text-white border-secondary" required />
                        </div>
                        <div class="col-md-2 d-grid">
                            <button type="submit" id="${containerId}_submitBtn" class="btn btn-sm btn-info text-dark fw-bold">
                                <i class="fa-solid fa-upload me-1"></i> Publish
                            </button>
                        </div>
                    </div>
                </form>
                <div id="${containerId}_alert" class="alert d-none small py-2 mt-2 mb-0"></div>

                <div class="mt-3 pt-2 border-top border-secondary">
                    <div class="d-flex justify-content-between align-items-center flex-wrap gap-2 mb-2">
                        <div class="small fw-bold text-light">
                            <i class="fa-solid fa-folder-open text-warning me-1"></i>
                            Previously Published Files (<span id="${containerId}_count">0</span>)
                        </div>
                        <div class="d-flex align-items-center gap-2 flex-wrap">
                            <div class="btn-group btn-group-sm" role="group">
                                <button type="button" id="${containerId}_scopeClassBtn" class="btn btn-sm btn-info text-dark fw-bold" onclick="window.setPublishDocsViewScope('${containerId}', 'CLASS')">Selected Class</button>
                                <button type="button" id="${containerId}_scopeAllBtn" class="btn btn-sm btn-outline-secondary" onclick="window.setPublishDocsViewScope('${containerId}', 'ALL')">All Classes</button>
                            </div>
                            <button type="button" id="${containerId}_delAllBtn" class="btn btn-sm btn-outline-danger d-none" onclick="window.deleteAllClassDocumentsForSection('${containerId}')">
                                <i class="fa-solid fa-trash-can me-1"></i> Delete All for Class
                            </button>
                        </div>
                    </div>
                    <div id="${containerId}_list" class="small text-muted">Loading published files...</div>
                </div>
            </div>
        `;
                // Pre-populate dropdowns with initial matched DB values then trigger filter sync
                const clsEl = document.getElementById(`${containerId}_cls`);
                const deptEl = document.getElementById(`${containerId}_dept`);
                const yearEl = document.getElementById(`${containerId}_year`);
                const secEl = document.getElementById(`${containerId}_sec`);
                if (clsEl && matchedInit.cls) clsEl.innerHTML = `<option value="${esc(matchedInit.cls)}">${esc(matchedInit.cls)}</option>`;
                if (deptEl && matchedInit.dept) deptEl.innerHTML = `<option value="${esc(matchedInit.dept)}">${esc(matchedInit.dept)}</option>`;
                if (yearEl && matchedInit.year) yearEl.innerHTML = `<option value="${esc(matchedInit.year)}">${esc(matchedInit.year)} Year</option>`;
                if (secEl && matchedInit.sec) secEl.innerHTML = `<option value="${esc(matchedInit.sec)}">${esc(matchedInit.sec)}</option>`;
                window._syncPublishDropdownOptions(containerId, null);

                const resolvedTarget = window._getPublishTargetSection(containerId);
                window.onPublishClassTargetChange(containerId, null);
                await window.loadCaPublishedDocuments?.(resolvedTarget, `${containerId}_list`);
            };

            window.openPublishClassFilesModal = async function () {
                let profile = window._myTeacherProfile || null;
                const effRole = (typeof getEffectiveRole === 'function'
                    ? getEffectiveRole()
                    : (typeof currentUserRole !== 'undefined' ? currentUserRole : localStorage.getItem('user_role')) || '').toUpperCase();
                const isAdminView = effRole === 'ADMIN' || window.location.pathname.includes('/admin');

                if (!profile && !isAdminView && typeof apiFetch === 'function') {
                    try {
                        const res = await apiFetch('/api/teachers/me');
                        if (res && res.ok) {
                            profile = await res.json();
                            window._myTeacherProfile = profile;
                        }
                    } catch (_) { }
                }

                const titleEl = document.querySelector('#publishClassFilesModal .modal-title');
                const subEl = document.getElementById('publishClassFilesSubtitle');
                if (titleEl) {
                    titleEl.innerHTML = isAdminView
                        ? '<i class="fa-solid fa-file-arrow-up me-2"></i>Publish PDF / Image File to Students (Class or All Classes)'
                        : '<i class="fa-solid fa-file-arrow-up me-2"></i>Publish PDF / Image File to Students (Class Only)';
                }
                if (subEl) {
                    subEl.textContent = isAdminView
                        ? 'Admin can publish PDFs/images to a selected Class, Year, Dept & Section or broadcast to All Classes.'
                        : 'Any subject-handling faculty or Class Advisor can publish PDFs/images to a selected Class, Year, Dept & Section.';
                }

                const defaultSec = (profile && profile.classAdvisorFor) || (typeof currentSection !== 'undefined' ? currentSection : '') || '';
                await window.renderPublishClassFilesWidget('facultyPublishDocsBody', defaultSec, isAdminView ? null : profile, false);
            };

            window.publishClassAdvisorDocument = async function (e, prefix) {
                e.preventDefault();
                const pid = prefix || 'caPublishWidgetMount';
                const hasSelector = Boolean(document.getElementById(`${pid}_year`));
                const widgetMeta = (window._publishWidgetState && window._publishWidgetState[pid]) || {};
                const isPublishAll = Boolean(widgetMeta.isAdminView && widgetMeta.publishTargetMode === 'ALL_CLASSES');
                const section = isPublishAll
                    ? 'ALL CLASSES'
                    : (hasSelector ? window._getPublishTargetSection(pid) : window._caCurrentSection);
                const clsLabel = isPublishAll ? '' : String(document.getElementById(`${pid}_cls`)?.value || '').trim();
                const faculty = window._caCurrentFaculty || window._myTeacherProfile;
                const alertBox = document.getElementById(`${pid}_alert`) || document.getElementById('caDocAlert');
                const title = String((document.getElementById(`${pid}_title`) || document.getElementById('caDocTitle'))?.value || '').trim();
                const rawNote = String((document.getElementById(`${pid}_note`) || document.getElementById('caDocNote'))?.value || '').trim();
                const fileInput = document.getElementById(`${pid}_file`) || document.getElementById('caDocFile');
                const file = fileInput?.files?.[0];

                if (!section || !file) {
                    alert(isPublishAll
                        ? 'Please choose a PDF or image file to publish to All Classes.'
                        : 'Please ensure a valid Class, Year, Dept & Section from DB is selected and choose a PDF or image file.');
                    return;
                }

                const note = isPublishAll
                    ? (rawNote || 'All Classes Circular / Notice (Admin)')
                    : ((clsLabel && rawNote && !rawNote.includes(clsLabel))
                        ? `${clsLabel} - ${rawNote}`
                        : (rawNote || (clsLabel ? `${clsLabel} Class Material / Notice` : '')));

                let publishedBy = widgetMeta.senderDisplay || '';
                if (!publishedBy && !isPublishAll && faculty) {
                    const baseName = faculty.displayName || faculty.name || `${faculty.firstName || ''} ${faculty.lastName || ''}`.trim();
                    const subj = String(faculty.subjectHandling || '').trim();
                    publishedBy = subj ? `${baseName} (${subj})` : baseName;
                }
                if (!publishedBy) {
                    publishedBy = widgetMeta.isAdminView ? 'Admin' : 'Faculty';
                }

                const fd = new FormData();
                fd.append('file', file);
                fd.append('sectionName', section);
                if (isPublishAll) {
                    fd.append('publishAllClasses', 'true');
                }
                fd.append('title', title || file.name);
                fd.append('note', note);
                fd.append('publishedBy', publishedBy);

                try {
                    const token = localStorage.getItem('jwt_token') || '';
                    const res = await fetch('/api/class-documents/publish', {
                        method: 'POST',
                        headers: token ? { 'Authorization': 'Bearer ' + token } : {},
                        body: fd
                    });
                    const data = await res.json().catch(() => ({}));
                    if (!res.ok) throw new Error(data.error || 'Failed to publish file.');

                    if (alertBox) {
                        alertBox.className = 'alert alert-success small py-2 mt-2 mb-0';
                        alertBox.innerText = isPublishAll
                            ? `Published "${data.title || file.name}" to All Classes (visible to all students).`
                            : `Published "${data.title || file.name}" to ${section} students (${clsLabel || 'Class Only'}).`;
                    }
                    const titleEl = document.getElementById(`${pid}_title`) || document.getElementById('caDocTitle');
                    const noteEl = document.getElementById(`${pid}_note`) || document.getElementById('caDocNote');
                    if (titleEl) titleEl.value = '';
                    if (noteEl) noteEl.value = '';
                    if (fileInput) fileInput.value = '';

                    await window.loadCaPublishedDocuments(section, `${pid}_list`);
                    showToast(
                        isPublishAll ? 'File Published to All Classes' : 'File Published to Class',
                        isPublishAll ? `${file.name} is now visible to all classes' students.` : `${file.name} is now visible to ${section} students.`
                    );
                } catch (err) {
                    if (alertBox) {
                        alertBox.className = 'alert alert-danger small py-2 mt-2 mb-0';
                        alertBox.innerText = 'Error: ' + err.message;
                    }
                }
            };

            window.loadCaPublishedDocuments = async function (section, listElId) {
                const targetId = listElId || 'caPublishWidgetMount_list';
                const prefix = targetId.replace(/_list$/, '');
                const state = window._publishWidgetState && window._publishWidgetState[prefix];
                const viewScope = state?.viewScope || 'CLASS';
                const listEl = document.getElementById(targetId) || document.getElementById('caPublishedDocsList');
                if (!listEl) return;
                if (viewScope !== 'ALL' && !section) {
                    listEl.innerHTML = _renderClassDocsList([], true, 'this class', targetId, viewScope);
                    return;
                }
                try {
                    const url = viewScope === 'ALL'
                        ? '/api/class-documents?all=true'
                        : '/api/class-documents?section=' + encodeURIComponent(section);
                    const res = await apiFetch(url);
                    if (!res || !res.ok) throw new Error('Load failed');
                    const docs = await res.json();
                    listEl.innerHTML = _renderClassDocsList(docs, true, section, targetId, viewScope);
                } catch (_) {
                    listEl.innerHTML = '<div class="text-danger small">Could not load published files.</div>';
                }
            };

            window.deleteClassAdvisorDocument = async function (docId, section, listElId) {
                if (!confirm('Delete this published PDF / image file? Students in that class will no longer see it.')) return;
                try {
                    const res = await apiFetch('/api/class-documents/' + docId, { method: 'DELETE' });
                    if (res && res.ok) {
                        const prefix = listElId ? listElId.replace(/_list$/, '') : 'caPublishWidgetMount';
                        const activeSec = document.getElementById(`${prefix}_cls`) ? window._getPublishTargetSection(prefix) : (section || window._caCurrentSection);
                        await window.loadCaPublishedDocuments(activeSec, listElId);
                        showToast('File Deleted', 'Removed previously published class file.');
                    }
                } catch (err) {
                    alert('Delete failed: ' + err.message);
                }
            };

            window.deleteAllClassDocumentsForSection = async function (prefix) {
                const section = window._getPublishTargetSection(prefix);
                if (!section) return;
                if (!confirm(`Delete ALL previously published PDF/image files for ${section}? This cannot be undone.`)) return;
                try {
                    const res = await apiFetch('/api/class-documents/section?sectionName=' + encodeURIComponent(section), { method: 'DELETE' });
                    const data = res ? await res.json().catch(() => ({})) : {};
                    if (!res || !res.ok) throw new Error(data.error || 'Failed to delete class files.');
                    await window.loadCaPublishedDocuments(section, `${prefix}_list`);
                    showToast('Class Files Deleted', `Deleted ${data.deletedCount || 0} published file(s) for ${section}.`);
                } catch (err) {
                    alert('Delete failed: ' + err.message);
                }
            };

            window.loadStudentClassDocuments = async function () {
                const bodyEl = document.getElementById('studentClassDocsBody');
                if (!bodyEl) return;
                try {
                    const res = await apiFetch('/api/class-documents');
                    if (!res || !res.ok) throw new Error('Could not fetch');
                    const docs = await res.json();
                    bodyEl.innerHTML = _renderClassDocsList(docs, false, currentSection || 'your class');
                } catch (_) {
                    bodyEl.innerHTML = '<div class="text-muted small">No published files available.</div>';
                }
            };

            window.previewClassDocument = async function (docId, title, contentType, fileName) {
                const modalEl = document.getElementById('classDocPreviewModal');
                const titleEl = document.getElementById('classDocPreviewTitle');
                const bodyEl = document.getElementById('classDocPreviewBody');
                const dlBtn = document.getElementById('classDocPreviewDownloadBtn');
                if (!modalEl || !bodyEl) return;

                if (titleEl) titleEl.innerHTML = `<i class="fa-solid fa-file-lines me-2"></i>${String(title || fileName || 'Class File')}`;
                bodyEl.innerHTML = '<div class="py-5"><div class="spinner-border text-info"></div><div class="small text-muted mt-2">Loading file...</div></div>';
                if (dlBtn) dlBtn.onclick = () => window.downloadClassDocument(docId, fileName);

                const modal = bootstrap.Modal.getOrCreateInstance(modalEl);
                modal.show();

                try {
                    const res = await apiFetch('/api/class-documents/' + docId + '/file');
                    if (!res || !res.ok) throw new Error('You do not have permission to view this file.');
                    const blob = await res.blob();
                    if (window._activeClassDocBlobUrl) URL.revokeObjectURL(window._activeClassDocBlobUrl);
                    const blobUrl = URL.createObjectURL(blob);
                    window._activeClassDocBlobUrl = blobUrl;

                    const isPdf = String(contentType || '').includes('pdf') || String(fileName || '').toLowerCase().endsWith('.pdf');
                    if (isPdf) {
                        bodyEl.innerHTML = `<iframe src="${blobUrl}" style="width:100%; height:72vh; border:none; border-radius:6px; background:#fff;"></iframe>`;
                    } else {
                        bodyEl.innerHTML = `<img src="${blobUrl}" alt="${String(title || fileName)}" style="max-width:100%; max-height:72vh; object-fit:contain; border-radius:6px;" />`;
                    }
                } catch (err) {
                    bodyEl.innerHTML = `<div class="alert alert-danger">${err.message}</div>`;
                }
            };

            window.downloadClassDocument = async function (docId, fileName) {
                try {
                    const res = await apiFetch('/api/class-documents/' + docId + '/file');
                    if (!res || !res.ok) throw new Error('Download failed.');
                    const blob = await res.blob();
                    const url = URL.createObjectURL(blob);
                    const a = document.createElement('a');
                    a.href = url;
                    a.download = fileName || 'class-document';
                    document.body.appendChild(a);
                    a.click();
                    a.remove();
                    setTimeout(() => URL.revokeObjectURL(url), 1000);
                } catch (err) {
                    alert(err.message);
                }
            };

            // =========================================================================
            // SMART STORED TIMETABLE SUGGESTION ENGINE (CLASS TT & FACULTY TT)
            // =========================================================================
            window._ttSuggestionCatalog = window._ttSuggestionCatalog || {
                subjects: [],
                staff: [],
                venues: [],
                departments: [],
                sections: [],
                loadedAt: 0,
                dirty: true
            };

            window.invalidateTtSuggestionCatalog = function (refreshNow) {
                window._ttSuggestionCatalog.dirty = true;
                if (refreshNow && typeof window.refreshTtSuggestionCatalog === 'function') {
                    window.refreshTtSuggestionCatalog(true);
                }
            };

            function _buildMergedTtCatalog(apiData) {
                const subjMap = new Map();
                const staffMap = new Map();
                const venueMap = new Map();
                const deptMap = new Map();
                const secMap = new Map();

                const addSubject = (label, code, title, faculty, venue, dept) => {
                    const clean = String(label || '').trim();
                    if (!clean || clean.toUpperCase() === 'FREE') return;
                    const k = clean.toUpperCase();
                    const prev = subjMap.get(k) || { label: clean, code: '', title: '', faculty: '', venue: '', dept: '' };
                    subjMap.set(k, {
                        label: prev.label || clean,
                        code: prev.code || String(code || '').trim(),
                        title: prev.title || String(title || '').trim(),
                        faculty: prev.faculty || String(faculty || '').trim(),
                        venue: prev.venue || String(venue || '').trim(),
                        dept: prev.dept || String(dept || '').trim().toUpperCase()
                    });
                };

                const addStaff = (name, empId, dept, handling) => {
                    const clean = String(name || '').trim();
                    if (!clean || clean === '-' || clean.toUpperCase() === 'TBA') return;
                    const k = clean.toUpperCase();
                    const prev = staffMap.get(k) || { label: clean, employeeId: '', dept: '', subjectHandling: '' };
                    staffMap.set(k, {
                        label: prev.label || clean,
                        employeeId: prev.employeeId || String(empId || '').trim(),
                        dept: prev.dept || String(dept || '').trim().toUpperCase(),
                        subjectHandling: prev.subjectHandling || String(handling || '').trim()
                    });
                };

                const addVenue = (name, building, type) => {
                    const clean = String(name || '').trim();
                    if (!clean || clean === '-' || clean.toUpperCase() === 'TBA' || clean.toUpperCase() === 'FREE') return;
                    const k = clean.toUpperCase();
                    const prev = venueMap.get(k) || { label: clean, building: '', type: '' };
                    venueMap.set(k, {
                        label: prev.label || clean,
                        building: prev.building || String(building || '').trim(),
                        type: prev.type || String(type || '').trim()
                    });
                };

                const addDept = (code, name) => {
                    const c = String(code || '').trim().toUpperCase();
                    if (!c) return;
                    if (!deptMap.has(c)) deptMap.set(c, { code: c, name: String(name || c).trim() });
                };

                const addSection = (secObj) => {
                    if (!secObj) return;
                    const name = String(secObj.sectionName || secObj.name || '').trim();
                    if (!name || /^\d+\s+CSE\s+II\s+CSE/i.test(name)) return;
                    const parts = name.split(/\s+/);
                    const year = String(secObj.year || (parts[0] && /^(I|II|III|IV)$/i.test(parts[0]) ? parts[0] : 'II')).toUpperCase();
                    const dept = String(secObj.dept || (parts.length >= 2 ? parts[1] : 'CSE')).toUpperCase();
                    const sectionCode = String(secObj.sectionCode || (parts.length >= 3 ? parts.slice(2).join(' ') : name)).toUpperCase();
                    addDept(dept, dept);
                    secMap.set(name.toUpperCase(), { sectionName: name, dept, year, sectionCode, semester: secObj.semester || null });
                };

                // 1. Live DB API data first
                if (apiData && typeof apiData === 'object') {
                    (apiData.subjects || []).forEach(s => addSubject(s.label, s.code, s.title, s.faculty, s.venue, s.dept));
                    (apiData.staff || []).forEach(t => addStaff(t.label, t.employeeId, t.dept, t.subjectHandling));
                    (apiData.venues || []).forEach(v => addVenue(v.label, v.building, v.type));
                    (apiData.departments || []).forEach(d => addDept(d.code, d.name));
                    (apiData.sections || []).forEach(addSection);
                }

                // 2. Local / in-memory resources (respecting newly added custom subjects/venues/staff/sections)
                if (typeof adminResources !== 'undefined' && adminResources) {
                    (adminResources.subjects || []).forEach(s => addSubject(s.short || s.code, s.code, s.title, s.faculty, s.venue, ''));
                    (adminResources.venues || []).forEach(v => {
                        if (typeof v === 'string') addVenue(v, '', 'Custom');
                        else if (v && v.name) addVenue(v.name, v.block, v.type || 'Custom');
                    });
                }
                if (typeof courseReferenceList !== 'undefined' && Array.isArray(courseReferenceList)) {
                    courseReferenceList.forEach(c => {
                        addSubject(c.short || (c.code || '').split(' ')[0], c.code, c.code, c.faculty, c.venue, '');
                        addStaff(c.faculty, '', '', c.short || '');
                        addVenue(c.venue, '', '');
                    });
                }
                if (typeof staffDirectory !== 'undefined' && Array.isArray(staffDirectory)) {
                    staffDirectory.forEach(s => addStaff(s.name, s.empId, s.dept, s.subjectHandling));
                }
                if (typeof window.staffDirectory !== 'undefined' && Array.isArray(window.staffDirectory)) {
                    window.staffDirectory.forEach(s => addStaff(s.name, s.empId, s.dept, s.subjectHandling));
                }
                if (typeof activeSections !== 'undefined' && Array.isArray(activeSections)) {
                    activeSections.forEach(s => {
                        addSection(s);
                        addVenue(s.classroom, s.block, 'Classroom');
                    });
                }
                if (Array.isArray(window.currentTimetableEntries)) {
                    window.currentTimetableEntries.forEach(e => {
                        addSubject(e.subjectName || e.subjectCode, e.subjectCode, e.subjectName, e.teacherName, e.roomNumber || e.labName, '');
                        addStaff(e.teacherName, '', '', '');
                        addVenue(e.roomNumber || e.labName, '', '');
                    });
                }
                ['SF 04', 'SF 05', 'Library', 'Intel AI Lab', 'Full Stack Lab', 'Cloud & DevOps Lab', 'COE Lab', '1CloudHub'].forEach(v => addVenue(v, '', 'Campus'));

                return {
                    subjects: Array.from(subjMap.values()).sort((a, b) => a.label.localeCompare(b.label)),
                    staff: Array.from(staffMap.values()).sort((a, b) => a.label.localeCompare(b.label)),
                    venues: Array.from(venueMap.values()).sort((a, b) => a.label.localeCompare(b.label)),
                    departments: Array.from(deptMap.values()).sort((a, b) => a.code.localeCompare(b.code)),
                    sections: Array.from(secMap.values()).sort((a, b) => a.sectionName.localeCompare(b.sectionName)),
                    assignments: (apiData && Array.isArray(apiData.assignments)) ? apiData.assignments : (window._ttSuggestionCatalog?.assignments || []),
                    loadedAt: Date.now(),
                    dirty: false
                };
            }

            function _normFacTokens(str) {
                if (!str) return [];
                let cleaned = String(str).trim();
                const commaIdx = cleaned.indexOf(',');
                if (commaIdx > 0) cleaned = cleaned.substring(0, commaIdx).trim();
                cleaned = cleaned.replace(/^(?:dr|mr|mrs|ms|miss|prof|smt|sri)\.?\s*/i, '').trim();
                cleaned = cleaned.replace(/^(?:dr|mr|mrs|ms|miss|prof|smt|sri)\.?\s*/i, '').trim();
                return cleaned.toLowerCase().split(/[^a-z0-9]+/).filter(Boolean);
            }

            function _phoneticFacCompact(tokens) {
                return tokens.filter(t => t.length >= 2).join('').replace(/ck/g, 'k').replace(/ee/g, 'i').replace(/oo/g, 'u');
            }

            function _facultyNamesMatchClient(queryStr, assignment) {
                if (!queryStr || !assignment) return false;
                const qRaw = String(queryStr).trim().toLowerCase();
                if (!qRaw || qRaw === '-' || qRaw === 'free' || qRaw === 'tba') return false;
                if (assignment.teacherUsername && assignment.teacherUsername.toLowerCase() === qRaw) return true;
                if (assignment.teacherEmployeeId && assignment.teacherEmployeeId.toLowerCase() === qRaw) return true;

                const qTokens = _normFacTokens(queryStr);
                if (qTokens.length === 0) return false;
                const qInitials = qTokens.filter(t => t.length === 1);
                const qLongJoined = _phoneticFacCompact(qTokens);

                const cands = [assignment.teacherDisplayName, assignment.teacherName, assignment.facultyText].filter(Boolean);
                for (const cand of cands) {
                    const cTokens = _normFacTokens(cand);
                    if (cTokens.length === 0) continue;
                    if ([...qTokens].sort().join('|') === [...cTokens].sort().join('|')) return true;
                    const cInitials = cTokens.filter(t => t.length === 1);
                    if (qInitials.length > 0 && cInitials.length > 0 && !qInitials.some(i => cInitials.includes(i))) {
                        continue;
                    }
                    const cLongJoined = _phoneticFacCompact(cTokens);
                    if (qLongJoined.length >= 4 && qLongJoined === cLongJoined) return true;
                    const qMain = qTokens.filter(t => t.length >= 3);
                    if (qMain.length > 0 && qMain.every(tok => cTokens.includes(tok))) return true;
                }
                return false;
            }

            function _resolveClientSlotNumFromKey(rawKey) {
                if (!rawKey) return 0;
                const k = String(rawKey).trim().toUpperCase();
                if (!k || k === 'TEA' || k === 'LUNCH') return 0;
                if (k === 'ACT' || k === 'ACTIVITY') return 8;
                const m = k.match(/^P(\d+)(?:_.*)?$/);
                if (!m) return 0;
                const n = parseInt(m[1], 10);
                if (n >= 1 && n <= 7) return n;
                return n === 8 ? 9 : n;
            }

            function _extractSlotContextFromInput(input) {
                if (!input || !input.id) return { day: '', slotNumber: 0, targetSection: '', prefix: '' };
                const ttbMatch = input.id.match(/^ttb_([A-Za-z]+)_(.+)$/);
                if (ttbMatch) {
                    return {
                        prefix: 'ttb',
                        day: ttbMatch[1],
                        slotNumber: _resolveClientSlotNumFromKey(ttbMatch[2]),
                        targetSection: (window.currentTimetableSection || '').trim()
                    };
                }
                const uatMatch = input.id.match(/^uat_([A-Za-z]+)_(.+)$/);
                if (uatMatch) {
                    const dept = (document.getElementById('uatDeptSelect')?.value || '').trim();
                    const year = (document.getElementById('uatYearSelect')?.value || '').trim();
                    const secCode = (document.getElementById('uatSecInput')?.value || '').trim().toUpperCase();
                    return {
                        prefix: 'uat',
                        day: uatMatch[1],
                        slotNumber: _resolveClientSlotNumFromKey(uatMatch[2]),
                        targetSection: (year && dept && secCode) ? `${year} ${dept} ${secCode}` : ''
                    };
                }
                const myMatch = input.id.match(/^myTt_([A-Za-z]+)_(.+)$/);
                if (myMatch) {
                    return {
                        prefix: 'myTt',
                        day: myMatch[1],
                        slotNumber: _resolveClientSlotNumFromKey(myMatch[2]),
                        targetSection: ''
                    };
                }
                const adminFacMatch = input.id.match(/^adminFacTt_([A-Za-z]+)_(.+)$/);
                if (adminFacMatch) {
                    return {
                        prefix: 'adminFacTt',
                        day: adminFacMatch[1],
                        slotNumber: _resolveClientSlotNumFromKey(adminFacMatch[2]),
                        targetSection: ''
                    };
                }
                return { day: '', slotNumber: 0, targetSection: '', prefix: '' };
            }

            const _FACULTY_SECTION_PATTERN = /^(I|II|III|IV|[1-4])\s+([A-Za-z&.-]{2,10})\s+([A-Za-z0-9]{1,4})$/i;
            const _PURE_ROOM_CODE_PATTERN = /^(?:FF|SF|TF|GF|LH|CR|LAB)\s*-?\s*\d+[A-Z]?$/i;
            const _CAMPUS_VENUES_LOWER = new Set([
                'fs lab', 'full stack lab', 'cloud lab', 'cloud & devops lab',
                'intel ai lab', 'coe lab', '1cloudhub', 'library', 'tba', 'seminar hall', 'auditorium'
            ]);

            function _looksLikeSectionToken(tok, cat) {
                if (!tok) return false;
                const clean = String(tok).trim().replace(/\s+/g, ' ');
                if (!clean) return false;
                if (_FACULTY_SECTION_PATTERN.test(clean)) return true;
                const list = (cat && Array.isArray(cat.sections)) ? cat.sections : [];
                return list.some(s => String(s.sectionName || '').trim().toLowerCase() === clean.toLowerCase());
            }

            function _isKnownVenueTokenClient(tok, cat) {
                if (!tok) return false;
                const clean = String(tok).trim();
                const low = clean.toLowerCase();
                if (!low || low === 'free' || low === '-') return false;
                if (_PURE_ROOM_CODE_PATTERN.test(clean)) return true;
                if (_CAMPUS_VENUES_LOWER.has(low)) return true;
                const venues = (cat && Array.isArray(cat.venues)) ? cat.venues : [];
                return venues.some(v => String(v.label || '').trim().toLowerCase() === low);
            }

            function _isPureVenueOrCorruptSubjectLabel(label, cat) {
                const clean = String(label || '').trim();
                if (!clean) return true;
                if (_PURE_ROOM_CODE_PATTERN.test(clean)) return true;
                if (_CAMPUS_VENUES_LOWER.has(clean.toLowerCase())) return true;
                if (_looksLikeSectionToken(clean, cat)) return true;
                return false;
            }

            window._parseFacultyCellTokens = function (rawVal) {
                const cat = window._ttSuggestionCatalog || {};
                const raw = String(rawVal || '').trim();
                if (!raw || /^(FREE|BREAK|TEA BREAK|LUNCH BREAK|-)$/i.test(raw)) {
                    return { subject: '', classStr: '', venue: '', dept: '', year: '', section: '', hasSection: false };
                }
                const firstSeg = raw.split('|')[0].trim();
                const parts = firstSeg.split(',').map(s => s.trim()).filter(Boolean);
                let secIdx = parts.findIndex(p => _looksLikeSectionToken(p, cat));
                let classStr = secIdx >= 0 ? parts[secIdx] : '';
                let subject = '';
                let venue = '';

                if (secIdx >= 0) {
                    const rem = parts.filter((_, idx) => idx !== secIdx);
                    if (rem.length >= 2) {
                        const r0IsVenue = _isKnownVenueTokenClient(rem[0], cat);
                        const r1IsVenue = _isKnownVenueTokenClient(rem[1], cat);
                        if (r0IsVenue && !r1IsVenue) {
                            venue = rem[0];
                            subject = rem[1];
                        } else {
                            subject = rem[0];
                            venue = rem.slice(1).join(', ');
                        }
                    } else if (rem.length === 1) {
                        if (_isKnownVenueTokenClient(rem[0], cat)) {
                            venue = rem[0];
                        } else {
                            subject = rem[0];
                        }
                    }
                } else {
                    if (parts.length >= 3) {
                        subject = parts[0];
                        classStr = parts[1];
                        venue = parts.slice(2).join(', ');
                    } else if (parts.length === 2) {
                        if (_isKnownVenueTokenClient(parts[0], cat) && !_isKnownVenueTokenClient(parts[1], cat)) {
                            venue = parts[0];
                            subject = parts[1];
                        } else {
                            subject = parts[0];
                            venue = _isKnownVenueTokenClient(parts[1], cat) ? parts[1] : '';
                            if (!venue) classStr = parts[1];
                        }
                    } else if (parts.length === 1) {
                        if (_isKnownVenueTokenClient(parts[0], cat)) venue = parts[0];
                        else subject = parts[0];
                    }
                }

                let dept = '', year = '', section = '';
                const clsMatch = classStr.match(_FACULTY_SECTION_PATTERN);
                if (clsMatch) {
                    const yrMap = { '1': 'I', '2': 'II', '3': 'III', '4': 'IV' };
                    year = yrMap[clsMatch[1]] || clsMatch[1].toUpperCase();
                    dept = clsMatch[2].toUpperCase();
                    section = clsMatch[3].toUpperCase();
                    classStr = `${year} ${dept} ${section}`;
                }
                return { subject, classStr, venue, dept, year, section, hasSection: Boolean(classStr) };
            };

            window._findInvalidFacultyCells = function (gridData, columns) {
                const invalid = [];
                if (!gridData || typeof gridData !== 'object') return invalid;
                const cols = Array.isArray(columns) ? columns : [];
                const colLabelByKey = {};
                cols.forEach(c => { if (c && c.key) colLabelByKey[c.key] = c.label || c.key; });
                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                days.forEach(day => {
                    const row = gridData[day];
                    if (!row || typeof row !== 'object') return;
                    Object.entries(row).forEach(([colKey, rawVal]) => {
                        const clean = String(rawVal || '').trim();
                        if (!clean || /^(FREE|BREAK|TEA BREAK|LUNCH BREAK|-)$/i.test(clean)) return;
                        const segments = clean.split('|').map(s => s.trim()).filter(Boolean);
                        for (const seg of segments) {
                            const parsed = window._parseFacultyCellTokens(seg);
                            if (parsed.hasSection && !parsed.subject) {
                                invalid.push({
                                    day,
                                    colKey,
                                    colLabel: colLabelByKey[colKey] || colKey,
                                    rawVal: clean,
                                    classStr: parsed.classStr,
                                    venue: parsed.venue
                                });
                                break;
                            }
                        }
                    });
                });
                return invalid;
            };

            window._normalizeFacultyGridBeforeSave = function (gridData, columns, inputPrefix) {
                if (!gridData || typeof gridData !== 'object') return;
                const days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
                days.forEach(day => {
                    const row = gridData[day];
                    if (!row || typeof row !== 'object') return;
                    Object.keys(row).forEach(colKey => {
                        const clean = String(row[colKey] || '').trim();
                        if (!clean || /^(FREE|BREAK|TEA BREAK|LUNCH BREAK|-)$/i.test(clean)) return;
                        const normSegs = clean.split('|').map(s => s.trim()).filter(Boolean).map(seg => {
                            const p = window._parseFacultyCellTokens(seg);
                            if (p.subject && p.classStr) {
                                return [p.subject, p.classStr, p.venue].filter(Boolean).join(', ');
                            }
                            return seg;
                        });
                        const nextVal = normSegs.join(' | ');
                        if (nextVal !== clean) {
                            row[colKey] = nextVal;
                            if (inputPrefix) {
                                const inp = document.getElementById(`${inputPrefix}_${day}_${colKey}`);
                                if (inp) inp.value = nextVal;
                            }
                        }
                    });
                });
            };

            function _getActiveFacultyContextForInput(input, cat) {
                const staffList = (cat && Array.isArray(cat.staff)) ? cat.staff : [];
                let targetUsername = '';
                let targetDisplay = '';
                if (input && input.closest('#adminFacTtBody')) {
                    const sel = document.getElementById('adminFacTtSelect');
                    targetUsername = (sel && sel.value) ? sel.value.trim().toLowerCase() : '';
                } else {
                    targetUsername = String(localStorage.getItem('sece_logged_in_user') || '').trim().toLowerCase();
                    targetDisplay = String(window.currentUserDisplayName || localStorage.getItem('user_name') || '').trim();
                }
                let matched = null;
                if (targetUsername) {
                    matched = staffList.find(t =>
                        (t.employeeId && t.employeeId.toLowerCase() === targetUsername) ||
                        (t.label && _facultyNamesMatchClient(targetUsername, { teacherDisplayName: t.label, teacherName: t.label }))
                    );
                }
                if (!matched && targetDisplay) {
                    matched = staffList.find(t => _facultyNamesMatchClient(targetDisplay, { teacherDisplayName: t.label, teacherName: t.label }));
                }
                if (!matched && input && !input.closest('#adminFacTtBody') && typeof window.staffDirectory !== 'undefined' && Array.isArray(window.staffDirectory)) {
                    const sd = window.staffDirectory.find(s =>
                        (s.username && s.username.toLowerCase() === targetUsername) ||
                        (targetDisplay && s.name && _facultyNamesMatchClient(targetDisplay, { teacherName: s.name }))
                    );
                    if (sd) matched = { label: sd.name, dept: sd.dept || '', subjectHandling: sd.subjectHandling || '' };
                }
                return {
                    username: targetUsername,
                    displayName: (matched && matched.label) || targetDisplay || targetUsername || 'Faculty',
                    dept: (matched && matched.dept) || '',
                    subjectHandling: (matched && matched.subjectHandling) || ''
                };
            }

            function _findClassSlotOwnerConflict(sectionName, day, slotNumber, facCtx) {
                if (!sectionName || !day || !slotNumber) return null;
                const cat = window._ttSuggestionCatalog || {};
                const list = Array.isArray(cat.assignments) ? cat.assignments : [];
                const cleanSec = String(sectionName).trim().toLowerCase();
                const cleanDay = String(day).trim().toLowerCase();
                const slotInt = parseInt(slotNumber, 10);
                for (const a of list) {
                    if (!a || String(a.sectionName || '').trim().toLowerCase() !== cleanSec) continue;
                    if (String(a.day || '').trim().toLowerCase() !== cleanDay) continue;
                    if (parseInt(a.slotNumber || 0, 10) !== slotInt) continue;
                    const ownMatch = (facCtx && facCtx.username && a.teacherUsername && a.teacherUsername.toLowerCase() === facCtx.username.toLowerCase()) ||
                        (facCtx && facCtx.displayName && _facultyNamesMatchClient(facCtx.displayName, a));
                    if (!ownMatch) {
                        const owner = a.teacherDisplayName || a.teacherName || 'Another faculty';
                        return {
                            owner,
                            subjectName: a.subjectName || '',
                            venue: a.venue || '',
                            message: `${sectionName} already has ${owner}${a.subjectName ? ` (${a.subjectName})` : ''} on ${a.day} Period ${slotInt}.`
                        };
                    }
                }
                return null;
            }

            window.findFacultyClassConflict = function (facultyText, day, slotNumber, targetSectionName) {
                if (!facultyText || !day || !slotNumber) return null;
                const cat = window._ttSuggestionCatalog || {};
                const list = Array.isArray(cat.assignments) ? cat.assignments : [];
                if (list.length === 0) return null;

                const cleanDay = String(day).trim().toLowerCase();
                const slotInt = parseInt(slotNumber, 10);
                const cleanSec = String(targetSectionName || '').trim().toLowerCase();

                const facSegments = String(facultyText).split(/[/&+]/).map(s => s.trim()).filter(Boolean);
                for (const a of list) {
                    if (!a || String(a.day || '').trim().toLowerCase() !== cleanDay) continue;
                    if (parseInt(a.slotNumber || 0, 10) !== slotInt) continue;
                    const existingSec = String(a.sectionName || '').trim();
                    if (cleanSec && existingSec.toLowerCase() === cleanSec) continue;
                    if (facSegments.some(seg => _facultyNamesMatchClient(seg, a))) {
                        const tLabel = a.teacherDisplayName || a.teacherName || facultyText;
                        const detail = [a.subjectName, a.venue].filter(Boolean).join(', ');
                        return {
                            existingSection: existingSec,
                            existingSubject: a.subjectName || '',
                            existingVenue: a.venue || '',
                            teacherDisplayName: tLabel,
                            day: a.day,
                            slotNumber: slotInt,
                            message: `${tLabel} is already assigned to ${existingSec}${detail ? ` (${detail})` : ''} on ${a.day} Period ${slotInt}.`
                        };
                    }
                }
                return null;
            };

            window.findGridFacultyConflicts = function (gridData, targetSectionName) {
                const conflicts = [];
                if (!gridData || typeof gridData !== 'object') return conflicts;
                for (const [day, periods] of Object.entries(gridData)) {
                    if (!periods || typeof periods !== 'object') continue;
                    for (const [colKey, cellVal] of Object.entries(periods)) {
                        const slotNum = _resolveClientSlotNumFromKey(colKey);
                        if (!slotNum || !cellVal || !String(cellVal).trim()) continue;
                        const parts = String(cellVal).split(',').map(s => s.trim());
                        const sub = parts[0] || '';
                        const fac = parts[1] || '';
                        if (!sub || sub.toUpperCase() === 'FREE' || !fac) continue;
                        const c = window.findFacultyClassConflict(fac, day, slotNum, targetSectionName);
                        if (c) conflicts.push(c);
                    }
                }
                return conflicts;
            };

            function _notifyInputSlotConflict(input, conflict) {
                const ctx = _extractSlotContextFromInput(input);
                const alertEl = ctx.prefix === 'ttb'
                    ? document.getElementById('ttBuilderConflictAlert')
                    : (ctx.prefix === 'uat' ? document.getElementById('uatAssignAlert') : null);
                if (alertEl) {
                    if (conflict) {
                        alertEl.className = ctx.prefix === 'ttb'
                            ? 'alert alert-danger py-2 px-3 small mt-2 mb-0'
                            : 'alert alert-warning py-2 mt-2 mb-0 small';
                        alertEl.innerHTML = `<i class="fa-solid fa-triangle-exclamation me-1"></i><strong>Faculty Already Assigned:</strong> ${conflict.message}`;
                    } else if (ctx.prefix === 'ttb') {
                        alertEl.className = 'alert alert-danger py-2 px-3 small d-none mt-2 mb-0';
                        alertEl.textContent = '';
                    }
                }
                if (conflict && typeof showToast === 'function') {
                    showToast('Faculty Already Assigned', conflict.message, 'warning');
                }
            }

            window.refreshTtSuggestionCatalog = async function (force = false) {
                const cat = window._ttSuggestionCatalog;
                const isFresh = !cat.dirty && cat.loadedAt && (Date.now() - cat.loadedAt < 4000);
                if (!force && isFresh) return cat;

                if (window._ttCatalogPromise) return window._ttCatalogPromise;

                window._ttCatalogPromise = (async () => {
                    let apiData = null;
                    try {
                        if (typeof apiFetch === 'function' && localStorage.getItem('jwt_token')) {
                            const res = await apiFetch('/api/operations/tt-suggestions');
                            if (res && res.ok) apiData = await res.json();
                        }
                    } catch (err) {
                        console.warn('Could not load live TT suggestions from backend:', err);
                    }
                    window._ttSuggestionCatalog = _buildMergedTtCatalog(apiData);
                    if (typeof populateEditSubjectSelect === 'function') populateEditSubjectSelect();
                    if (typeof populateEditVenueSelect === 'function') populateEditVenueSelect();
                    if (window._smartTtState && window._smartTtState.activeInput) {
                        window._renderSmartTtPopover();
                    }
                    return window._ttSuggestionCatalog;
                })();

                try {
                    return await window._ttCatalogPromise;
                } finally {
                    window._ttCatalogPromise = null;
                }
            };

            window._smartTtState = {
                activeInput: null,
                mode: 'CLASS',
                step: 'subject',
                subject: '',
                staff: '',
                dept: '',
                year: '',
                section: '',
                classStr: '',
                venue: '',
                filterText: ''
            };

            function _handleSmartTtPopoverClick(e) {
                e.stopPropagation();
                const st = window._smartTtState;
                const stepBtn = e.target.closest('[data-tt-step]');
                if (stepBtn) {
                    st.step = stepBtn.getAttribute('data-tt-step');
                    st.filterText = '';
                    window._renderSmartTtPopover();
                    return;
                }
                const quickBtn = e.target.closest('[data-tt-quick]');
                if (quickBtn) {
                    const raw = quickBtn.getAttribute('data-tt-quick') || '';
                    const segs = raw.split(',').map(x => x.trim());
                    st.subject = segs[0] || st.subject;
                    st.staff = segs[1] || '';
                    st.venue = segs[2] || '';
                    const ctx = _extractSlotContextFromInput(st.activeInput);
                    const conflict = (st.mode === 'CLASS' && ctx.day && ctx.slotNumber)
                        ? window.findFacultyClassConflict(st.staff, ctx.day, ctx.slotNumber, ctx.targetSection)
                        : null;
                    _notifyInputSlotConflict(st.activeInput, conflict);
                    _commitSmartTtStateToInput(!conflict);
                    return;
                }
                const pickBtn = e.target.closest('[data-tt-pick]');
                if (pickBtn) {
                    const kind = pickBtn.getAttribute('data-tt-pick');
                    const val = pickBtn.getAttribute('data-val') || '';
                    st.filterText = '';
                    if (kind === 'subject') {
                        st.subject = val;
                        if (st.mode === 'CLASS') {
                            st.step = 'staff';
                        } else {
                            st.step = st.classStr ? (!st.venue ? 'venue' : 'dept') : 'dept';
                        }
                        _commitSmartTtStateToInput(false);
                    } else if (kind === 'staff') {
                        const ctx = _extractSlotContextFromInput(st.activeInput);
                        const conflict = (st.mode === 'CLASS' && ctx.day && ctx.slotNumber)
                            ? window.findFacultyClassConflict(val, ctx.day, ctx.slotNumber, ctx.targetSection)
                            : null;
                        st.staff = val;
                        if (!conflict) {
                            st.step = 'venue';
                        }
                        _notifyInputSlotConflict(st.activeInput, conflict);
                        _commitSmartTtStateToInput(false);
                    } else if (kind === 'dept') {
                        st.dept = val;
                        st.year = '';
                        st.section = '';
                        st.classStr = '';
                        st.step = 'year';
                        _commitSmartTtStateToInput(false);
                    } else if (kind === 'year') {
                        st.year = val;
                        st.section = '';
                        st.classStr = '';
                        st.step = 'section';
                        _commitSmartTtStateToInput(false);
                    } else if (kind === 'section') {
                        st.section = val;
                        st.classStr = pickBtn.getAttribute('data-full-sec') || [st.year, st.dept, st.section].filter(Boolean).join(' ');
                        st.step = !st.subject ? 'subject' : 'venue';
                        _commitSmartTtStateToInput(false);
                    } else if (kind === 'venue') {
                        st.venue = val;
                        if (st.mode === 'FACULTY' && !st.subject) {
                            st.step = st.classStr ? 'subject' : 'dept';
                            _commitSmartTtStateToInput(false);
                        } else if (st.mode === 'FACULTY' && !st.classStr) {
                            st.step = 'dept';
                            _commitSmartTtStateToInput(false);
                        } else {
                            _commitSmartTtStateToInput(true);
                        }
                    }
                    return;
                }
                const actionBtn = e.target.closest('[data-tt-action]');
                if (actionBtn) {
                    const action = actionBtn.getAttribute('data-tt-action');
                    if (action === 'free' && st.activeInput) {
                        window._smartTtInternalSync = true;
                        try {
                            st.activeInput.value = '';
                            st.activeInput.dispatchEvent(new Event('input', { bubbles: true }));
                            st.activeInput.dispatchEvent(new Event('change', { bubbles: true }));
                        } finally {
                            window._smartTtInternalSync = false;
                        }
                    }
                    window.closeSmartTtPopover();
                }
            }

            function _getSmartTtPopover(targetInput) {
                let pop = document.getElementById('smartTtSuggestionPopover');
                if (!pop) {
                    pop = document.createElement('div');
                    pop.id = 'smartTtSuggestionPopover';
                    pop.setAttribute('tabindex', '-1');
                    pop.style.display = 'none';
                    pop.addEventListener('mousedown', (e) => {
                        e.stopPropagation();
                        // Keep input focus cleanly so clicking inside popover never steals/loses cell state
                        if (e.target && e.target.tagName !== 'INPUT') e.preventDefault();
                    });
                    pop.addEventListener('click', _handleSmartTtPopoverClick);
                }
                const host = (targetInput && targetInput.closest('.modal')) || document.body;
                if (pop.parentNode !== host) host.appendChild(pop);
                return pop;
            }

            function _parseSmartTtInputIntoState(input, mode) {
                const raw = String(input.value || '').trim();
                const parts = raw ? raw.split(',').map(s => s.trim()) : [];
                const st = window._smartTtState;
                st.mode = mode;
                st.filterText = '';
                if (mode === 'CLASS') {
                    st.subject = parts[0] || '';
                    st.staff = parts[1] || '';
                    st.venue = parts[2] || '';
                    st.dept = '';
                    st.year = '';
                    st.section = '';
                    st.classStr = '';
                    st.step = !st.subject ? 'subject' : (!st.staff ? 'staff' : (!st.venue ? 'venue' : 'subject'));
                } else {
                    const parsed = window._parseFacultyCellTokens(raw);
                    st.subject = parsed.subject || '';
                    st.staff = '';
                    st.classStr = parsed.classStr || '';
                    st.venue = parsed.venue || '';
                    st.dept = parsed.dept || '';
                    st.year = parsed.year || '';
                    st.section = parsed.section || '';
                    if (!st.subject) {
                        st.step = 'subject';
                    } else if (!st.classStr) {
                        st.step = 'dept';
                    } else if (!st.venue) {
                        st.step = 'venue';
                    } else {
                        st.step = 'subject';
                    }
                }
            }

            function _commitSmartTtStateToInput(closeAfter = false) {
                const st = window._smartTtState;
                const input = st.activeInput;
                if (!input) return;

                const pieces = [];
                if (st.mode === 'CLASS') {
                    if (st.subject) pieces.push(st.subject);
                    if (st.staff || st.venue) pieces.push(st.staff || '');
                    if (st.venue) pieces.push(st.venue);
                } else {
                    const cls = st.classStr || ((st.year && st.dept && st.section) ? `${st.year} ${st.dept} ${st.section}` : '');
                    st.classStr = cls;
                    if (st.subject) pieces.push(st.subject);
                    if (cls) pieces.push(cls);
                    if (st.venue) pieces.push(st.venue);
                }

                const formatted = pieces.join(', ').replace(/,\s*$/, '');
                window._smartTtInternalSync = true;
                try {
                    input.value = formatted;
                    input.dispatchEvent(new Event('input', { bubbles: true }));
                    input.dispatchEvent(new Event('change', { bubbles: true }));
                } finally {
                    window._smartTtInternalSync = false;
                }

                if (closeAfter) {
                    window.closeSmartTtPopover();
                } else {
                    window._renderSmartTtPopover();
                }
            }

            window.closeSmartTtPopover = function () {
                const pop = document.getElementById('smartTtSuggestionPopover');
                if (pop) pop.style.display = 'none';
                window._smartTtState.activeInput = null;
            };

            function _positionSmartTtPopover(pop, input) {
                if (!pop || !input) return;
                const rect = input.getBoundingClientRect();
                const popW = Math.min(380, window.innerWidth - 16);
                pop.style.width = popW + 'px';
                const popH = Math.min(pop.offsetHeight || 290, 350);

                let top = rect.bottom + 6;
                if (top + popH > window.innerHeight - 10 && rect.top - popH - 6 > 10) {
                    top = rect.top - popH - 6;
                }
                let left = rect.left;
                if (left + popW > window.innerWidth - 8) {
                    left = Math.max(8, window.innerWidth - popW - 8);
                }
                pop.style.top = `${Math.max(8, top)}px`;
                pop.style.left = `${Math.max(8, left)}px`;
            }

            window._renderSmartTtPopover = function () {
                const st = window._smartTtState;
                const input = st.activeInput;
                if (!input || !document.body.contains(input)) {
                    window.closeSmartTtPopover();
                    return;
                }

                const pop = _getSmartTtPopover(input);
                const cat = window._ttSuggestionCatalog || { subjects: [], staff: [], venues: [], departments: [], sections: [] };
                const esc = (v) => String(v || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
                const q = String(st.filterText || '').trim().toLowerCase();

                const steps = st.mode === 'CLASS'
                    ? [
                        { id: 'subject', label: '1. Subject', val: st.subject },
                        { id: 'staff', label: '2. Staff', val: st.staff },
                        { id: 'venue', label: '3. Venue', val: st.venue }
                    ]
                    : [
                        { id: 'subject', label: '1. Subject', val: st.subject },
                        { id: 'dept', label: '2. Dept', val: st.dept },
                        { id: 'year', label: '3. Year', val: st.year },
                        { id: 'section', label: '4. Sec', val: st.section },
                        { id: 'venue', label: '5. Venue', val: st.venue }
                    ];

                const tabsHtml = steps.map(s => {
                    const active = st.step === s.id;
                    const done = Boolean(s.val);
                    const cls = active
                        ? 'tt-pop-tab-active'
                        : (done ? 'btn-outline-success text-success' : 'tt-pop-tab-idle');
                    return `<button type="button" class="btn btn-sm ${cls} py-0 px-2" style="font-size:0.72rem;" data-tt-step="${s.id}">${s.label}${s.val ? `: ${esc(s.val)}` : ''}</button>`;
                }).join('');

                let quickHtml = '';
                let itemsHtml = '';
                let hintText = '';

                if (st.step === 'subject') {
                    if (st.mode === 'FACULTY') {
                        const facCtx = _getActiveFacultyContextForInput(input, cat);
                        const slotCtx = _extractSlotContextFromInput(input);
                        if (st.classStr && slotCtx.day && slotCtx.slotNumber) {
                            const secConflict = _findClassSlotOwnerConflict(st.classStr, slotCtx.day, slotCtx.slotNumber, facCtx);
                            if (secConflict) {
                                quickHtml += `<div class="alert alert-danger py-1 px-2 mb-2" style="font-size:0.72rem;">
                    <i class="fa-solid fa-triangle-exclamation me-1"></i><strong>Slot Occupied:</strong> ${esc(secConflict.message)}
                </div>`;
                            }
                        }
                        hintText = st.classStr
                            ? `Select Subject handled by ${esc(facCtx.displayName)} for <strong>${esc(st.classStr)}</strong> (next: Venue):`
                            : `Select Subject handled by ${esc(facCtx.displayName)} (next: Dept → Year → Section):`;

                        const handledTokens = String(facCtx.subjectHandling || '')
                            .split(/[,/|]+/)
                            .map(s => s.trim())
                            .filter(s => s && !_isPureVenueOrCorruptSubjectLabel(s, cat));

                        const mergedSubjects = new Map();
                        handledTokens.forEach(tok => {
                            const k = tok.toUpperCase();
                            mergedSubjects.set(k, { label: tok, code: '', faculty: facCtx.displayName, venue: '', dept: facCtx.dept || '', isOwn: true });
                        });

                        (cat.subjects || []).forEach(s => {
                            if (_isPureVenueOrCorruptSubjectLabel(s.label, cat)) return;
                            const k = String(s.label || '').trim().toUpperCase();
                            const facMatches = (s.faculty && facCtx.displayName && _facultyNamesMatchClient(facCtx.displayName, { teacherDisplayName: s.faculty, teacherName: s.faculty }))
                                || handledTokens.some(tok => tok.toUpperCase() === k || (s.code && s.code.toUpperCase() === tok.toUpperCase()));
                            const existing = mergedSubjects.get(k);
                            if (existing) {
                                mergedSubjects.set(k, {
                                    ...s,
                                    isOwn: true,
                                    faculty: s.faculty || existing.faculty
                                });
                            } else {
                                mergedSubjects.set(k, { ...s, isOwn: Boolean(facMatches) });
                            }
                        });

                        const list = Array.from(mergedSubjects.values())
                            .filter(s => !q || s.label.toLowerCase().includes(q) || (s.title || '').toLowerCase().includes(q) || (s.code || '').toLowerCase().includes(q))
                            .sort((a, b) => {
                                if (a.isOwn !== b.isOwn) return a.isOwn ? -1 : 1;
                                const aDept = st.dept && a.dept === st.dept ? 1 : 0;
                                const bDept = st.dept && b.dept === st.dept ? 1 : 0;
                                if (aDept !== bDept) return bDept - aDept;
                                return String(a.label).localeCompare(String(b.label));
                            });

                        itemsHtml = list.length ? list.map(s => {
                            const meta = [s.isOwn ? 'You handle' : '', s.dept, s.venue].filter(Boolean).join(' • ');
                            return `<button type="button" class="btn btn-sm ${s.isOwn ? 'btn-outline-warning' : 'btn-outline-info'} tt-pop-item text-start d-flex flex-column py-1 px-2" style="max-width:100%;" data-tt-pick="subject" data-val="${esc(s.label)}">
                <span class="fw-bold tt-pop-item-title" style="font-size:0.78rem;">${esc(s.label)}</span>
                ${meta ? `<span class="tt-pop-item-meta text-truncate" style="font-size:0.66rem; max-width:165px;">${esc(meta)}</span>` : ''}
            </button>`;
                        }).join('') : '<div class="text-muted small py-2">No matching subjects. Type Subject, Class, Venue manually or add in Manage Resources.</div>';
                    } else {
                        hintText = 'Pick a stored Subject (auto-advances to next step):';
                        const list = (cat.subjects || []).filter(s =>
                            !_isPureVenueOrCorruptSubjectLabel(s.label, cat) &&
                            (!q || s.label.toLowerCase().includes(q) || (s.title || '').toLowerCase().includes(q) || (s.code || '').toLowerCase().includes(q))
                        );
                        itemsHtml = list.length ? list.map(s => {
                            const meta = [s.code && s.code !== s.label ? s.code : '', s.faculty, s.venue].filter(Boolean).join(' • ');
                            return `<button type="button" class="btn btn-sm btn-outline-info tt-pop-item text-start d-flex flex-column py-1 px-2" style="max-width:100%;" data-tt-pick="subject" data-val="${esc(s.label)}">
                <span class="fw-bold tt-pop-item-title" style="font-size:0.78rem;">${esc(s.label)}</span>
                ${meta ? `<span class="tt-pop-item-meta text-truncate" style="font-size:0.66rem; max-width:155px;">${esc(meta)}</span>` : ''}
            </button>`;
                        }).join('') : '<div class="text-muted small py-2">No matching subjects. Type any custom subject or add in Manage Resources.</div>';
                    }
                } else if (st.step === 'staff') {
                    hintText = 'Pick Staff / Faculty (auto-advances to Venue):';
                    const slotCtx = _extractSlotContextFromInput(input);
                    const selectedConflict = (slotCtx.day && slotCtx.slotNumber && st.staff)
                        ? window.findFacultyClassConflict(st.staff, slotCtx.day, slotCtx.slotNumber, slotCtx.targetSection)
                        : null;
                    if (selectedConflict) {
                        quickHtml += `<div class="alert alert-danger py-1 px-2 mb-2" style="font-size:0.72rem;">
                <i class="fa-solid fa-triangle-exclamation me-1"></i><strong>Already Assigned:</strong> ${esc(selectedConflict.message)}
            </div>`;
                    }
                    const subMatch = (cat.subjects || []).find(s => s.label.toUpperCase() === st.subject.toUpperCase());
                    if (subMatch && subMatch.faculty) {
                        const defFull = [st.subject, subMatch.faculty, subMatch.venue || ''].filter(Boolean).join(', ');
                        const mappedConflict = (slotCtx.day && slotCtx.slotNumber)
                            ? window.findFacultyClassConflict(subMatch.faculty, slotCtx.day, slotCtx.slotNumber, slotCtx.targetSection)
                            : null;
                        quickHtml += `<div class="mb-2">
                <button type="button" class="btn btn-sm ${mappedConflict ? 'btn-warning text-dark' : 'btn-success'} w-100 text-start py-1 px-2" style="font-size:0.74rem;" data-tt-quick="${esc(defFull)}">
                    <i class="fa-solid ${mappedConflict ? 'fa-triangle-exclamation' : 'fa-bolt'} me-1"></i>Use Stored Mapping: <strong>${esc(subMatch.faculty)}</strong>${subMatch.venue ? ` (${esc(subMatch.venue)})` : ''}${mappedConflict ? ` <span class="badge bg-danger text-white ms-1">Already in ${esc(mappedConflict.existingSection)}</span>` : ''}
                </button>
            </div>`;
                    }
                    const list = (cat.staff || []).filter(t =>
                        !q || t.label.toLowerCase().includes(q) || (t.dept || '').toLowerCase().includes(q) || (t.employeeId || '').toLowerCase().includes(q)
                    );
                    itemsHtml = list.length ? list.map(t => {
                        const busy = (slotCtx.day && slotCtx.slotNumber)
                            ? window.findFacultyClassConflict(t.label, slotCtx.day, slotCtx.slotNumber, slotCtx.targetSection)
                            : null;
                        const meta = [t.dept, t.subjectHandling].filter(Boolean).join(' • ');
                        return `<button type="button" class="btn btn-sm ${busy ? 'btn-outline-danger' : 'btn-outline-warning'} tt-pop-item text-start d-flex flex-column py-1 px-2" data-tt-pick="staff" data-val="${esc(t.label)}">
                <span class="fw-semibold tt-pop-item-title" style="font-size:0.76rem;">${esc(t.label)}</span>
                ${busy ? `<span class="badge bg-danger text-white mt-1" style="font-size:0.62rem;">Already in ${esc(busy.existingSection)} (${esc(busy.existingSubject)})</span>` : (meta ? `<span class="tt-pop-item-meta text-truncate" style="font-size:0.66rem; max-width:155px;">${esc(meta)}</span>` : '')}
            </button>`;
                    }).join('') : '<div class="text-muted small py-2">No matching staff found. Add faculty in Manage Faculty Details to see them here.</div>';
                } else if (st.step === 'venue') {
                    hintText = (st.mode === 'FACULTY' && !st.subject)
                        ? 'Pick Venue (note: Subject is still required next):'
                        : 'Pick Venue / Room / Lab to finish:';
                    if (st.mode === 'FACULTY' && st.subject) {
                        const subMatch = (cat.subjects || []).find(s => s.label.toUpperCase() === st.subject.toUpperCase());
                        if (subMatch && subMatch.venue) {
                            quickHtml += `<div class="mb-2">
                <button type="button" class="btn btn-sm btn-success w-100 text-start py-1 px-2" style="font-size:0.74rem;" data-tt-pick="venue" data-val="${esc(subMatch.venue)}">
                    <i class="fa-solid fa-bolt me-1"></i>Use Stored Venue for ${esc(st.subject)}: <strong>${esc(subMatch.venue)}</strong>
                </button>
            </div>`;
                        }
                    }
                    const list = (cat.venues || []).filter(v =>
                        !q || v.label.toLowerCase().includes(q) || (v.building || '').toLowerCase().includes(q) || (v.type || '').toLowerCase().includes(q)
                    );
                    itemsHtml = list.length ? list.map(v => {
                        const meta = [v.type, v.building].filter(Boolean).join(' • ');
                        return `<button type="button" class="btn btn-sm btn-outline-success tt-pop-item text-start d-flex flex-column py-1 px-2" data-tt-pick="venue" data-val="${esc(v.label)}">
                <span class="fw-bold tt-pop-item-title" style="font-size:0.76rem;">${esc(v.label)}</span>
                ${meta ? `<span class="tt-pop-item-meta" style="font-size:0.65rem;">${esc(meta)}</span>` : ''}
            </button>`;
                    }).join('') : '<div class="text-muted small py-2">No matching venues found. Add venues in Manage Venues / Resources.</div>';
                } else if (st.step === 'dept') {
                    hintText = 'Select Department (next: Year → Section):';
                    const list = (cat.departments || []).filter(d =>
                        !q || d.code.toLowerCase().includes(q) || (d.name || '').toLowerCase().includes(q)
                    );
                    itemsHtml = list.length ? list.map(d =>
                        `<button type="button" class="btn btn-sm ${st.dept === d.code ? 'tt-pop-tab-active' : 'btn-outline-info tt-pop-item tt-pop-item-title'} py-1 px-2" data-tt-pick="dept" data-val="${esc(d.code)}">
                ${esc(d.code)}${d.name && d.name !== d.code ? ` <small class="opacity-75">(${esc(d.name)})</small>` : ''}
            </button>`
                    ).join('') : '<div class="text-muted small py-2">No departments found.</div>';
                } else if (st.step === 'year') {
                    hintText = `Select Year${st.dept ? ` for ${esc(st.dept)}` : ''} (next: Section):`;
                    const yrs = new Set(['I', 'II', 'III', 'IV']);
                    (cat.sections || []).forEach(s => {
                        if (!st.dept || s.dept === st.dept) yrs.add(s.year || 'II');
                    });
                    const order = ['I', 'II', 'III', 'IV'];
                    const list = Array.from(yrs).sort((a, b) => order.indexOf(a) - order.indexOf(b));
                    itemsHtml = list.map(y => {
                        const count = (cat.sections || []).filter(s => (!st.dept || s.dept === st.dept) && s.year === y).length;
                        return `<button type="button" class="btn btn-sm ${st.year === y ? 'tt-pop-tab-active' : 'btn-outline-info tt-pop-item tt-pop-item-title'} py-1 px-3" data-tt-pick="year" data-val="${esc(y)}">
                ${esc(y)} Year ${count ? `<span class="badge bg-secondary ms-1">${count}</span>` : ''}
            </button>`;
                    }).join('');
                } else if (st.step === 'section') {
                    const ctxLabel = [st.year, st.dept].filter(Boolean).join(' ') || 'Class';
                    hintText = `Select Section for ${esc(ctxLabel)} (next: ${!st.subject ? 'Subject' : 'Venue'}):`;
                    const slotCtx = _extractSlotContextFromInput(input);
                    const facCtx = _getActiveFacultyContextForInput(input, cat);
                    const matching = (cat.sections || []).filter(s =>
                        (!st.dept || s.dept === st.dept) &&
                        (!st.year || s.year === st.year) &&
                        (!q || s.sectionCode.toLowerCase().includes(q) || s.sectionName.toLowerCase().includes(q))
                    );
                    const shownCodes = new Set();
                    const buttons = [];
                    matching.forEach(s => {
                        shownCodes.add(s.sectionCode);
                        const occupied = (slotCtx.day && slotCtx.slotNumber)
                            ? _findClassSlotOwnerConflict(s.sectionName, slotCtx.day, slotCtx.slotNumber, facCtx)
                            : null;
                        buttons.push(`<button type="button" class="btn btn-sm ${occupied ? 'btn-outline-danger' : 'btn-outline-warning'} tt-pop-item tt-pop-item-title fw-semibold py-1 px-2 text-start" data-tt-pick="section" data-val="${esc(s.sectionCode)}" data-full-sec="${esc(s.sectionName)}">
                <span>${esc(s.sectionCode)} <small class="tt-pop-item-meta">(${esc(s.sectionName)})</small></span>
                ${occupied ? `<div class="badge bg-danger text-white mt-1 d-block" style="font-size:0.6rem;">Taken: ${esc(occupied.owner)}</div>` : ''}
            </button>`);
                    });
                    itemsHtml = buttons.length ? buttons.join('') : '<div class="text-muted small py-2">No sections stored for this Dept & Year yet. Create a section in Manage Sections to see it here.</div>';
                }

                pop.innerHTML = `
        <div class="d-flex justify-content-between align-items-center mb-2 pb-1 border-bottom border-secondary">
            <span class="fw-bold text-info" style="font-size:0.75rem;">
                <i class="fa-solid fa-wand-magic-sparkles me-1"></i>${st.mode === 'FACULTY' ? 'Faculty TT Quick Assign' : 'Period Quick Assign'}
            </span>
            <div class="d-flex gap-1">
                <button type="button" class="btn btn-xs tt-pop-done-btn py-0 px-2" style="font-size:0.68rem;" data-tt-action="free">Set FREE</button>
                <button type="button" class="btn btn-xs tt-pop-done-btn py-0 px-2" style="font-size:0.68rem;" data-tt-action="close">Done</button>
            </div>
        </div>
        <div class="d-flex flex-wrap gap-1 mb-2">${tabsHtml}</div>
        ${quickHtml}
        <div class="text-muted mb-1" style="font-size:0.7rem;">${hintText}</div>
        <div class="d-flex flex-wrap gap-1" style="max-height:190px; overflow-y:auto;">${itemsHtml}</div>
    `;

                pop.style.display = 'block';
                _positionSmartTtPopover(pop, input);
            };

            function _detectTtCellMode(el) {
                if (!el || el.tagName !== 'INPUT' || el.type !== 'text') return null;
                if (el.closest('#ttBuilderGrid') || el.closest('#uatGridBody')) return 'CLASS';
                if (el.closest('#myTimetableBody') || el.closest('#adminFacTtBody')) return 'FACULTY';
                return null;
            }

            (function _initSmartTtSuggestionDelegation() {
                if (window._smartTtDelegationBound) return;
                window._smartTtDelegationBound = true;

                const openForInput = (el) => {
                    const mode = _detectTtCellMode(el);
                    if (!mode) return;
                    const alreadyOpen = window._smartTtState.activeInput === el;
                    window._smartTtState.activeInput = el;
                    if (!alreadyOpen) _parseSmartTtInputIntoState(el, mode);
                    window.refreshTtSuggestionCatalog(false);
                    window._renderSmartTtPopover();
                };

                document.addEventListener('focusin', (e) => {
                    const el = e.target;
                    if (_detectTtCellMode(el)) openForInput(el);
                });

                document.addEventListener('click', (e) => {
                    const el = e.target;
                    const mode = _detectTtCellMode(el);
                    if (mode) {
                        openForInput(el);
                        return;
                    }
                    const pop = document.getElementById('smartTtSuggestionPopover');
                    if (pop && pop.style.display === 'block' && !pop.contains(el)) {
                        window.closeSmartTtPopover();
                    }
                });

                document.addEventListener('input', (e) => {
                    if (window._smartTtInternalSync) return;
                    const el = e.target;
                    const mode = _detectTtCellMode(el);
                    if (!mode || window._smartTtState.activeInput !== el) return;
                    const val = String(el.value || '');
                    const segs = val.split(',');
                    const segIdx = Math.min(segs.length - 1, 2);
                    window._smartTtState.filterText = (segs[segIdx] || '').trim();
                    if (mode === 'CLASS') {
                        window._smartTtState.subject = (segs[0] || '').trim();
                        window._smartTtState.staff = (segs[1] || '').trim();
                        window._smartTtState.venue = (segs[2] || '').trim();
                        const ctx = _extractSlotContextFromInput(el);
                        if (ctx.day && ctx.slotNumber && window._smartTtState.staff) {
                            const conflict = window.findFacultyClassConflict(window._smartTtState.staff, ctx.day, ctx.slotNumber, ctx.targetSection);
                            _notifyInputSlotConflict(el, conflict);
                        }
                    } else {
                        const parsed = window._parseFacultyCellTokens(val);
                        window._smartTtState.subject = parsed.subject || '';
                        window._smartTtState.classStr = parsed.classStr || '';
                        window._smartTtState.venue = parsed.venue || '';
                        window._smartTtState.dept = parsed.dept || window._smartTtState.dept;
                        window._smartTtState.year = parsed.year || window._smartTtState.year;
                        window._smartTtState.section = parsed.section || window._smartTtState.section;
                    }
                    window._renderSmartTtPopover();
                });

            document.addEventListener('keydown', (e) => {
                if (e.key === 'Escape') window.closeSmartTtPopover();
            });

            document.addEventListener('hidden.bs.modal', () => {
                window.closeSmartTtPopover();
            });

            window.addEventListener('resize', () => {
                const pop = document.getElementById('smartTtSuggestionPopover');
                if (pop && pop.style.display === 'block' && window._smartTtState.activeInput) {
                    _positionSmartTtPopover(pop, window._smartTtState.activeInput);
                }
            });

            document.addEventListener('scroll', () => {
                const pop = document.getElementById('smartTtSuggestionPopover');
                if (pop && pop.style.display === 'block' && window._smartTtState.activeInput) {
                    _positionSmartTtPopover(pop, window._smartTtState.activeInput);
                }
            }, true);
        })();

// =========================================================
// FACULTY LEAVE & SUBSTITUTION ARRANGEMENT FORM (FACULTY VIEW ONLY)
// =========================================================
(function () {
    const FACULTY_SUB_PERIOD_TIMINGS = [
        '08.40 - 09.40',
        '09.40 - 10.40',
        '11.00 - 12.00',
        '12.00 - 01.00',
        '01.40 - 02.30',
        '02.30 - 03.20',
        '03.20 - 04.10'
    ];

    function _formatWeekday(dateStr) {
        if (!dateStr) return '';
        const d = new Date(`${dateStr}T00:00:00`);
        if (Number.isNaN(d.getTime())) return '';
        return ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'][d.getDay()] || '';
    }

    function _findTeacherForForm(nameOrTeacher, teachers) {
        if (!nameOrTeacher || !Array.isArray(teachers)) return null;
        if (typeof nameOrTeacher === 'object' && nameOrTeacher.id) {
            const byId = teachers.find(t => String(t.id) === String(nameOrTeacher.id));
            if (byId) return byId;
        }
        const empId = typeof nameOrTeacher === 'object' ? String(nameOrTeacher.employeeId || '').trim().toLowerCase() : '';
        if (empId) {
            const byEmp = teachers.find(t => String(t.employeeId || '').trim().toLowerCase() === empId);
            if (byEmp) return byEmp;
        }
        const candidate = typeof nameOrTeacher === 'object' ? _getFacultyDisplayName(nameOrTeacher) : String(nameOrTeacher || '').trim();
        if (!candidate || candidate === '-') return null;
        const normTarget = typeof normalizeStaffCompare === 'function'
            ? normalizeStaffCompare(candidate)
            : candidate.toLowerCase();
        return teachers.find(t => {
            const tName = _getFacultyDisplayName(t);
            const normT = typeof normalizeStaffCompare === 'function' ? normalizeStaffCompare(tName) : tName.toLowerCase();
            return normT && (normT === normTarget || normT.includes(normTarget) || normTarget.includes(normT));
        }) || null;
    }

    function _getTimetableSlotMeta(sub, absentTeacher, coverageList, teacherEntries, allEntries) {
        const pIdx = Number.isInteger(Number(sub.pIdx)) ? Number(sub.pIdx) : Number(sub.periodIndex);
        const slotNumber = Number.isInteger(pIdx) ? pIdx + 1 : null;
        const secNorm = typeof normalizeSectionCompare === 'function'
            ? normalizeSectionCompare(sub.sectionName || sub.section)
            : String(sub.sectionName || sub.section || '').trim().toUpperCase();
        const dayStr = String(sub.day || _formatWeekday(sub.date) || '').trim().toLowerCase();

        let venue = '';
        let periodSubject = '';

        // 1. Check backend coverage requests first (they store subjectName & venueName)
        const cov = (Array.isArray(coverageList) ? coverageList : []).find(c =>
            c.date === sub.date &&
            Number(c.periodIndex) === pIdx &&
            (typeof normalizeSectionCompare === 'function'
                ? normalizeSectionCompare(c.sectionName || c.section) === secNorm
                : true)
        );
        if (cov) {
            venue = String(cov.venueName || cov.venue || '').trim();
            periodSubject = String(cov.subjectName || cov.subject || '').trim();
        }

        // 2. Check teacher/global timetable entries
        const combinedEntries = [
            ...(Array.isArray(teacherEntries) ? teacherEntries : []),
            ...(Array.isArray(allEntries) ? allEntries : [])
        ];
        if (slotNumber && combinedEntries.length > 0) {
            const match = combinedEntries.find(e => {
                const eSlot = Number(e.slotNumber);
                const eSec = typeof normalizeSectionCompare === 'function'
                    ? normalizeSectionCompare(e.sectionName || e.section)
                    : String(e.sectionName || e.section || '').trim().toUpperCase();
                const eDay = String(e.day || '').trim().toLowerCase();
                const matchesTeacher = absentTeacher?.id && e.teacherId
                    ? String(absentTeacher.id) === String(e.teacherId)
                    : true;
                return eSlot === slotNumber && eSec === secNorm && (!dayStr || eDay === dayStr) && matchesTeacher;
            }) || combinedEntries.find(e => {
                const eSlot = Number(e.slotNumber);
                const eSec = typeof normalizeSectionCompare === 'function'
                    ? normalizeSectionCompare(e.sectionName || e.section)
                    : String(e.sectionName || e.section || '').trim().toUpperCase();
                const eDay = String(e.day || '').trim().toLowerCase();
                return eSlot === slotNumber && eSec === secNorm && (!dayStr || eDay === dayStr);
            });
            if (match) {
                if (!venue) venue = String(match.roomNumber || match.labName || '').trim();
                if (!periodSubject) periodSubject = String(match.subjectName || match.subjectCode || '').trim();
            }
        }

        // 3. Fallback to in-memory timetableData
        if ((!venue || !periodSubject) && typeof timetableData !== 'undefined' && Number.isInteger(pIdx)) {
            const rawSec = sub.sectionName || sub.section || '';
            const dayName = sub.day || _formatWeekday(sub.date);
            const secObj = timetableData[rawSec] || timetableData[Object.keys(timetableData).find(k =>
                (typeof normalizeSectionCompare === 'function' ? normalizeSectionCompare(k) : k.toUpperCase()) === secNorm
            ) || ''];
            const cell = secObj && secObj[dayName] ? secObj[dayName][pIdx] : null;
            if (cell) {
                if (!venue) venue = String(cell.venue || '').trim();
                if (!periodSubject) periodSubject = String(cell.sub || '').trim();
            }
        }

        // Fetch Subject Handling directly from the Teacher profile by Faculty ID / record
        const facultySubjectHandling = String(absentTeacher?.subjectHandling || '').trim();
        let subjectDisplay = '-';
        if (periodSubject && facultySubjectHandling && periodSubject.toLowerCase() !== facultySubjectHandling.toLowerCase()) {
            subjectDisplay = `${periodSubject} (${facultySubjectHandling})`;
        } else {
            subjectDisplay = facultySubjectHandling || periodSubject || '-';
        }

        const timing = (Number.isInteger(pIdx) && FACULTY_SUB_PERIOD_TIMINGS[pIdx])
            ? FACULTY_SUB_PERIOD_TIMINGS[pIdx]
            : '-';

        return {
            timing,
            venue: venue || '-',
            subjectDisplay
        };
    }

    function _buildLeaveSubFormHtml(state) {
        const {
            myTeacher,
            teachers,
            substitutionsList,
            coverageList,
            leavesList,
            teacherEntries,
            allEntries,
            focusDate,
            toDate,
            scope
        } = state;

        const myName = myTeacher ? _getFacultyDisplayName(myTeacher) : (resolveLoggedInFacultyRecord()?.name || '-');
        const myEmpId = myTeacher?.employeeId || '-';
        const myDesignation = myTeacher?.designation || 'Faculty';
        const myDept = myTeacher?.department?.name || myTeacher?.department?.code || resolveLoggedInFacultyRecord()?.dept || '-';
        const myUser = String(myTeacher?.user?.username || localStorage.getItem('sece_logged_in_user') || '').toLowerCase();

        // Filter substitutions belonging to the logged-in faculty (as assigning/absent faculty OR substitute faculty)
        const matchingTeacherKeys = [myName, myTeacher?.displayName, myTeacher?.firstName, myEmpId, myUser].filter(Boolean);
        const matchesMe = (candidate) => {
            if (!candidate) return false;
            const rec = myTeacher || { name: myName, displayName: myName };
            if (typeof isMatchingFaculty === 'function' && isMatchingFaculty(candidate, rec)) return true;
            const cLower = String(candidate).trim().toLowerCase();
            return matchingTeacherKeys.some(k => String(k).trim().toLowerCase() === cLower);
        };

        const startDate = String(focusDate || todayDateStr());
        const endDate = (scope === 'RANGE' && toDate && String(toDate) >= startDate)
            ? String(toDate)
            : startDate;

        const myAllSubs = (Array.isArray(substitutionsList) ? substitutionsList : []).filter(sub =>
            matchesMe(sub.originalFaculty) ||
            matchesMe(sub.substituteFaculty) ||
            (myUser && String(sub.assignedBy || '').trim().toLowerCase() === myUser)
        );

        const filteredSubs = myAllSubs.filter(sub => {
            const d = String(sub.date || '');
            if (scope === 'ALL') return true;
            if (scope === 'RANGE') return d >= startDate && d <= endDate;
            return d === startDate;
        }).sort((a, b) => {
            const dCmp = String(a.date || '').localeCompare(String(b.date || ''));
            if (dCmp !== 0) return dCmp;
            const pA = Number.isInteger(Number(a.pIdx)) ? Number(a.pIdx) : Number(a.periodIndex || 0);
            const pB = Number.isInteger(Number(b.pIdx)) ? Number(b.pIdx) : Number(b.periodIndex || 0);
            return pA - pB;
        });

        // Collect matching leave records for the selected date / range / all
        const activeLeaves = (Array.isArray(leavesList) ? leavesList : []).filter(lv => {
            const isMine = (myTeacher?.id && String(lv.teacherId) === String(myTeacher.id)) || matchesMe(lv.staffName);
            if (!isMine) return false;
            const d = String(lv.date || '');
            if (scope === 'ALL') return true;
            if (scope === 'RANGE') return d >= startDate && d <= endDate;
            return d === startDate;
        }).sort((a, b) => String(a.date || '').localeCompare(String(b.date || '')));

        const distinctReasons = Array.from(new Set(
            activeLeaves.map(lv => String(lv.reason || '').trim()).filter(Boolean)
        ));
        const firstSubReason = filteredSubs.find(s => s.reason)?.reason || '';
        const leaveReasonText = distinctReasons.join('; ') || firstSubReason;

        let absentDateLabel = '-';
        if (scope === 'ALL') {
            if (activeLeaves.length > 0) {
                const dMin = activeLeaves[0].date;
                const dMax = activeLeaves[activeLeaves.length - 1].date;
                absentDateLabel = dMin === dMax
                    ? `${dMin}${_formatWeekday(dMin) ? ' (' + _formatWeekday(dMin) + ')' : ''}`
                    : `${dMin} to ${dMax} (${activeLeaves.length} Day(s))`;
            } else {
                absentDateLabel = 'All Recorded Dates';
            }
        } else if (scope === 'RANGE' && endDate > startDate) {
            const rangeDaysCount = (typeof _enumerateLeaveDates === 'function')
                ? _enumerateLeaveDates(startDate, endDate).length
                : (Math.round((new Date(`${endDate}T00:00:00`) - new Date(`${startDate}T00:00:00`)) / 86400000) + 1);
            absentDateLabel = `${startDate} (${_formatWeekday(startDate)}) to ${endDate} (${_formatWeekday(endDate)}) — ${rangeDaysCount || activeLeaves.length} Day(s)`;
        } else {
            absentDateLabel = `${startDate}${_formatWeekday(startDate) ? ' (' + _formatWeekday(startDate) + ')' : ''}`;
        }

        const absentStatusText = activeLeaves.length > 0
            ? (filteredSubs.length > 0
                ? `On Leave (${leaveReasonText || 'Approved Leave'})`
                : `On Leave — Leave Only (${leaveReasonText || 'No Substitutions Arranged'})`)
            : (filteredSubs.length > 0
                ? `Substitution Arranged${firstSubReason ? ' (' + firstSubReason + ')' : ''}`
                : 'Available / No Leave Marked');

        const rowsHtml = filteredSubs.length > 0
            ? filteredSubs.map(sub => {
                const pIdx = Number.isInteger(Number(sub.pIdx)) ? Number(sub.pIdx) : Number(sub.periodIndex);
                const absentTeacher = _findTeacherForForm(sub.originalFaculty, teachers)
                    || (matchesMe(sub.originalFaculty) ? myTeacher : null);
                const subTeacher = _findTeacherForForm(sub.substituteFaculty, teachers);

                const absentFacultyName = absentTeacher ? _getFacultyDisplayName(absentTeacher) : (sub.originalFaculty || myName);
                const absentFacultyLabel = absentTeacher?.employeeId
                    ? `${absentFacultyName} (${absentTeacher.employeeId})`
                    : absentFacultyName;

                const subFacultyName = subTeacher ? _getFacultyDisplayName(subTeacher) : (sub.substituteFaculty || '-');
                const subDesig = subTeacher?.designation || '';
                const subDept = subTeacher?.department?.code || subTeacher?.department?.name || '';
                const subMeta = [subDesig, subDept].filter(Boolean).join(', ');
                const subFacultyLabel = subMeta ? `${subFacultyName} (${subMeta})` : subFacultyName;

                const meta = _getTimetableSlotMeta(sub, absentTeacher, coverageList, teacherEntries, allEntries);
                const secLabel = sub.sectionName || sub.section || '';
                const periodLabel = Number.isInteger(pIdx)
                    ? `Period ${pIdx + 1}${secLabel ? ' (' + secLabel + ')' : ''}`
                    : (secLabel || '-');

                return `
                    <tr>
                        <td style="border:1px solid #334155;padding:7px 8px;white-space:nowrap;">${escapeHtml(sub.date || '-')}</td>
                        <td style="border:1px solid #334155;padding:7px 8px;">${escapeHtml(absentFacultyLabel)}</td>
                        <td style="border:1px solid #334155;padding:7px 8px;font-weight:600;">${escapeHtml(periodLabel)}</td>
                        <td style="border:1px solid #334155;padding:7px 8px;white-space:nowrap;">${escapeHtml(meta.timing)}</td>
                        <td style="border:1px solid #334155;padding:7px 8px;">${escapeHtml(meta.venue)}</td>
                        <td style="border:1px solid #334155;padding:7px 8px;">${escapeHtml(meta.subjectDisplay)}</td>
                        <td style="border:1px solid #334155;padding:7px 8px;font-weight:600;color:#0f5132;">${escapeHtml(subFacultyLabel)}</td>
                    </tr>`;
            }).join('')
            : (activeLeaves.length > 0
                ? activeLeaves.map(lv => `
                    <tr>
                        <td style="border:1px solid #334155;padding:7px 8px;white-space:nowrap;">${escapeHtml(lv.date || '-')} (${escapeHtml(_formatWeekday(lv.date))})</td>
                        <td style="border:1px solid #334155;padding:7px 8px;">${escapeHtml(myEmpId !== '-' ? `${myName} (${myEmpId})` : myName)}</td>
                        <td style="border:1px solid #334155;padding:7px 8px;font-weight:600;color:#991b1b;">Leave Applied Only</td>
                        <td style="border:1px solid #334155;padding:7px 8px;">Full Day / No Sub</td>
                        <td style="border:1px solid #334155;padding:7px 8px;">-</td>
                        <td style="border:1px solid #334155;padding:7px 8px;">${escapeHtml(myTeacher?.subjectHandling || '-')}</td>
                        <td style="border:1px solid #334155;padding:7px 8px;color:#475569;font-style:italic;">No Substitution (Reason: ${escapeHtml(lv.reason || 'On Leave')})</td>
                    </tr>`).join('')
                : `<tr>
                    <td colspan="7" style="border:1px solid #334155;padding:18px;text-align:center;color:#64748b;">
                        No leave or period substitutions recorded for ${scope === 'ALL' ? 'your account' : absentDateLabel}. Apply Leave or assign a substitute in <strong>Availability / Sub</strong> to auto-populate this form.
                    </td>
                </tr>`);

        return `
            <div id="facultyLeaveSubFormSheet" style="width:100%;max-width:980px;background:#ffffff;color:#0f172a;padding:28px 32px;border-radius:6px;border:1px solid #cbd5e1;box-shadow:0 8px 24px rgba(0,0,0,0.25);font-family:'Inter',Arial,sans-serif;">
                <!-- Centered High-Quality Official College Banner (PIC 1) -->
                <div style="width:100%;display:flex;align-items:center;justify-content:center;border-bottom:2px solid #0f172a;padding-bottom:14px;margin-bottom:16px;text-align:center;">
                    <img id="facultySubFormCollegeLogo" src="/images/sece-header-banner.png?v=3" alt="Sri Eshwar College of Engineering" style="display:block;width:680px;max-width:100%;height:auto;object-fit:contain;margin:0 auto;" />
                </div>

                <div style="text-align:center;font-size:13.5px;font-weight:800;letter-spacing:0.7px;text-transform:uppercase;color:#0f172a;background:#e2e8f0;border:1px solid #94a3b8;padding:7px 12px;margin-bottom:16px;">
                    FACULTY LEAVE &amp; CLASS SUBSTITUTION ARRANGEMENT FORM
                </div>

                <!-- Faculty & Leave Absence Details -->
                <table style="width:100%;border-collapse:collapse;margin-bottom:18px;font-size:12.5px;">
                    <tbody>
                        <tr>
                            <td style="border:1px solid #334155;background:#f8fafc;font-weight:700;padding:7px 10px;width:22%;">Name of the Faculty</td>
                            <td style="border:1px solid #334155;padding:7px 10px;width:28%;font-weight:600;">${escapeHtml(myName)}</td>
                            <td style="border:1px solid #334155;background:#f8fafc;font-weight:700;padding:7px 10px;width:22%;">Faculty ID</td>
                            <td style="border:1px solid #334155;padding:7px 10px;width:28%;">${escapeHtml(myEmpId)}</td>
                        </tr>
                        <tr>
                            <td style="border:1px solid #334155;background:#f8fafc;font-weight:700;padding:7px 10px;">Designation</td>
                            <td style="border:1px solid #334155;padding:7px 10px;">${escapeHtml(myDesignation)}</td>
                            <td style="border:1px solid #334155;background:#f8fafc;font-weight:700;padding:7px 10px;">Department</td>
                            <td style="border:1px solid #334155;padding:7px 10px;">${escapeHtml(myDept)}</td>
                        </tr>
                        <tr>
                            <td style="border:1px solid #334155;background:#f8fafc;font-weight:700;padding:7px 10px;">Faculty Absent Date</td>
                            <td style="border:1px solid #334155;padding:7px 10px;">${escapeHtml(absentDateLabel)}</td>
                            <td style="border:1px solid #334155;background:#f8fafc;font-weight:700;padding:7px 10px;">Leave / Status Details</td>
                            <td style="border:1px solid #334155;padding:7px 10px;">${escapeHtml(absentStatusText)}</td>
                        </tr>
                    </tbody>
                </table>

                <!-- Substitution Arrangement Table Grid -->
                <div style="font-size:12.5px;font-weight:700;margin-bottom:6px;color:#0f172a;">Substitution Arrangement Details:</div>
                <table style="width:100%;border-collapse:collapse;font-size:12px;margin-bottom:26px;">
                    <thead>
                        <tr style="background:#0f172a;color:#ffffff;text-align:left;">
                            <th style="border:1px solid #334155;padding:8px;">Date of Substitution</th>
                            <th style="border:1px solid #334155;padding:8px;">Faculty Name</th>
                            <th style="border:1px solid #334155;padding:8px;">Period</th>
                            <th style="border:1px solid #334155;padding:8px;">Timings of Period</th>
                            <th style="border:1px solid #334155;padding:8px;">Venue</th>
                            <th style="border:1px solid #334155;padding:8px;">Subject Handling</th>
                            <th style="border:1px solid #334155;padding:8px;">Substitution Handling Faculty</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${rowsHtml}
                    </tbody>
                </table>

                <!-- Signature Row -->
                <div style="display:flex;justify-content:space-between;align-items:flex-end;margin-top:34px;padding-top:12px;border-top:1px dashed #cbd5e1;font-size:12px;color:#334155;">
                    <div style="text-align:center;min-width:170px;">
                        <div style="height:26px;"></div>
                        <div style="border-top:1px solid #475569;padding-top:4px;font-weight:600;">Signature of Faculty</div>
                    </div>
                    <div style="text-align:center;min-width:190px;">
                        <div style="height:26px;"></div>
                        <div style="border-top:1px solid #475569;padding-top:4px;font-weight:600;">Signature of Substitute Faculty</div>
                    </div>
                    <div style="text-align:center;min-width:170px;">
                        <div style="height:26px;"></div>
                        <div style="border-top:1px solid #475569;padding-top:4px;font-weight:600;">HOD / Principal</div>
                    </div>
                </div>
                <div style="text-align:right;font-size:10.5px;color:#64748b;margin-top:10px;">
                    Auto-generated on ${escapeHtml(new Date().toLocaleString())}
                </div>
            </div>`;
    }

    async function _loadLeaveSubFormData(focusDate) {
        const [meRes, teachersRes, subsRes, covRes, leavesRes, allTtRes] = await Promise.allSettled([
            apiFetch('/api/teachers/me'),
            apiFetch('/api/teachers'),
            apiFetch('/api/operations/substitutions'),
            apiFetch('/api/operations/coverage'),
            apiFetch('/api/faculty-leaves'),
            apiFetch('/api/timetable')
        ]);

        const myTeacher = (meRes.status === 'fulfilled' && meRes.value?.ok) ? await meRes.value.json().catch(() => null) : null;
        const teachers = (teachersRes.status === 'fulfilled' && teachersRes.value?.ok) ? await teachersRes.value.json().catch(() => []) : [];
        const substitutionsList = (subsRes.status === 'fulfilled' && subsRes.value?.ok) ? await subsRes.value.json().catch(() => []) : [];
        const coverageList = (covRes.status === 'fulfilled' && covRes.value?.ok) ? await covRes.value.json().catch(() => []) : [];
        const leavesList = (leavesRes.status === 'fulfilled' && leavesRes.value?.ok) ? await leavesRes.value.json().catch(() => []) : [];
        const allEntries = (allTtRes.status === 'fulfilled' && allTtRes.value?.ok) ? await allTtRes.value.json().catch(() => []) : [];

        let teacherEntries = [];
        const resolvedMe = myTeacher || _findTeacherForForm(resolveLoggedInFacultyRecord(), teachers);
        if (resolvedMe?.id) {
            try {
                const ttMeRes = await apiFetch(`/api/timetable/teacher/${encodeURIComponent(resolvedMe.id)}`);
                if (ttMeRes?.ok) {
                    const list = await ttMeRes.json().catch(() => []);
                    if (Array.isArray(list)) teacherEntries = list;
                }
            } catch (_) { }
        }

        return {
            myTeacher: resolvedMe,
            teachers: Array.isArray(teachers) ? teachers : [],
            substitutionsList: Array.isArray(substitutionsList) ? substitutionsList : [],
            coverageList: Array.isArray(coverageList) ? coverageList : [],
            leavesList: Array.isArray(leavesList) ? leavesList : [],
            teacherEntries,
            allEntries: Array.isArray(allEntries) ? allEntries : []
        };
    }

    window.renderFacultyLeaveSubForm = async function () {
        if (currentUserRole !== 'FACULTY') return;
        const container = document.getElementById('facultyLeaveSubFormContainer');
        if (!container) return;

        const dateEl = document.getElementById('facultySubFormDate');
        const toDateEl = document.getElementById('facultySubFormToDate');
        const scopeEl = document.getElementById('facultySubFormScope');
        const focusDate = (dateEl && dateEl.value) ? dateEl.value : todayDateStr();
        if (dateEl && !dateEl.value) dateEl.value = focusDate;
        const toDate = (toDateEl && toDateEl.value && toDateEl.value >= focusDate) ? toDateEl.value : focusDate;
        if (toDateEl && (!toDateEl.value || toDateEl.value < focusDate)) toDateEl.value = toDate;
        const scope = scopeEl ? scopeEl.value : (toDate > focusDate ? 'RANGE' : 'DATE');

        container.innerHTML = '<div class="text-center text-white py-5"><span class="spinner-border spinner-border-sm me-2"></span>Generating Leave / Substitution Form...</div>';
        const data = await _loadLeaveSubFormData(focusDate);
        window._facultyLeaveSubFormState = { ...data, focusDate, toDate, scope };
        container.innerHTML = _buildLeaveSubFormHtml(window._facultyLeaveSubFormState);
    };

    window.openFacultyLeaveSubFormModal = async function (options = {}) {
        if (currentUserRole !== 'FACULTY') {
            alert('Leave & Substitution Form is available only in Faculty View.');
            return;
        }
        const dateEl = document.getElementById('facultySubFormDate');
        const toDateEl = document.getElementById('facultySubFormToDate');
        const scopeEl = document.getElementById('facultySubFormScope');
        const autoBadge = document.getElementById('facultyLeaveSubFormAutoBadge');
        const startVal = options.focusDate || todayDateStr();
        const endVal = (options.toDate && options.toDate >= startVal) ? options.toDate : startVal;
        if (dateEl) dateEl.value = startVal;
        if (toDateEl) toDateEl.value = endVal;
        if (scopeEl) scopeEl.value = options.scope || (endVal > startVal ? 'RANGE' : 'DATE');
        if (autoBadge) autoBadge.classList.toggle('d-none', !options.autoGenerated);

        if (!options.keepOpen) {
            try {
                const subModalEl = document.getElementById('substitutionModal');
                const subInst = subModalEl ? bootstrap.Modal.getInstance(subModalEl) : null;
                if (subInst && subModalEl.classList.contains('show')) subInst.hide();
            } catch (_) { }
            const modalEl = document.getElementById('facultyLeaveSubFormModal');
            if (modalEl) {
                bootstrap.Modal.getOrCreateInstance(modalEl).show();
            }
        }
        await window.renderFacultyLeaveSubForm();
    };

    async function _ensureScriptLoaded(src, isReady) {
        if (isReady()) return true;
        await new Promise((resolve) => {
            const existing = Array.from(document.querySelectorAll('script')).find(s => String(s.src || '').includes(src));
            if (existing) {
                existing.addEventListener('load', resolve, { once: true });
                existing.addEventListener('error', resolve, { once: true });
                setTimeout(resolve, 2500);
                return;
            }
            const s = document.createElement('script');
            s.src = src;
            s.async = false;
            s.onload = resolve;
            s.onerror = resolve;
            document.head.appendChild(s);
            setTimeout(resolve, 3500);
        });
        return isReady();
    }

    let _bannerDataUrlPromise = null;
    function _getBannerDataUrl() {
        if (_bannerDataUrlPromise) return _bannerDataUrlPromise;
        _bannerDataUrlPromise = fetch('/images/sece-header-banner.png?v=3')
            .then(r => r.ok ? r.blob() : null)
            .then(blob => {
                if (!blob) return null;
                return new Promise(res => {
                    const reader = new FileReader();
                    reader.onloadend = () => res(reader.result || null);
                    reader.onerror = () => res(null);
                    reader.readAsDataURL(blob);
                });
            })
            .catch(() => null);
        return _bannerDataUrlPromise;
    }

    async function _captureLeaveSubFormCanvas() {
        const sheet = document.getElementById('facultyLeaveSubFormSheet');
        if (!sheet) throw new Error('Form preview is not ready.');
        const hasHtml2Canvas = await _ensureScriptLoaded('/js/vendor/html2canvas.min.js', () => typeof window.html2canvas === 'function' || typeof html2canvas === 'function');
        const h2c = typeof window.html2canvas === 'function' ? window.html2canvas : (typeof html2canvas === 'function' ? html2canvas : null);
        if (!hasHtml2Canvas || !h2c) throw new Error('Image capture library could not be loaded.');

        const dataUrl = await _getBannerDataUrl();
        const host = document.createElement('div');
        host.style.cssText = 'position:fixed;left:-12000px;top:0;width:980px;background:#ffffff;padding:0;margin:0;z-index:-1;';
        const clone = sheet.cloneNode(true);
        clone.style.width = '980px';
        clone.style.maxWidth = '980px';
        clone.style.boxShadow = 'none';
        host.appendChild(clone);
        document.body.appendChild(host);

        try {
            const logoImg = clone.querySelector('#facultySubFormCollegeLogo');
            if (logoImg) {
                if (dataUrl) logoImg.src = dataUrl;
                if (!logoImg.complete) {
                    await new Promise(resolve => {
                        logoImg.onload = resolve;
                        logoImg.onerror = resolve;
                        setTimeout(resolve, 1500);
                    });
                }
                if (typeof logoImg.decode === 'function') {
                    await logoImg.decode().catch(() => {});
                }
            }
            return await h2c(clone, {
                backgroundColor: '#ffffff',
                scale: 3,
                width: 980,
                windowWidth: 1100,
                useCORS: true,
                allowTaint: false,
                logging: false
            });
        } finally {
            document.body.removeChild(host);
        }
    }

    function _getLeaveSubFormFileBase() {
        const st = window._facultyLeaveSubFormState;
        const empSlug = String(st?.myTeacher?.employeeId || localStorage.getItem('sece_logged_in_user') || 'FACULTY')
            .replace(/[^a-zA-Z0-9_-]/g, '_');
        const startSlug = String(st?.focusDate || todayDateStr()).replace(/[^0-9-]/g, '');
        const endSlug = (st?.scope === 'RANGE' && st?.toDate && st.toDate > st.focusDate)
            ? `_to_${String(st.toDate).replace(/[^0-9-]/g, '')}`
            : '';
        return `SECE_LEAVE_SUBSTITUTION_FORM_${empSlug}_${startSlug}${endSlug}`;
    }

    function _triggerBlobOrDataDownload(blobOrUrl, fileName) {
        const isUrl = typeof blobOrUrl === 'string';
        const url = isUrl ? blobOrUrl : URL.createObjectURL(blobOrUrl);
        const link = document.createElement('a');
        link.download = fileName;
        link.href = url;
        link.style.display = 'none';
        document.body.appendChild(link);
        link.click();
        document.body.removeChild(link);
        if (!isUrl) setTimeout(() => URL.revokeObjectURL(url), 4000);
    }

    window.downloadFacultySubFormPNG = async function () {
        if (currentUserRole !== 'FACULTY') return;
        try {
            if (!document.getElementById('facultyLeaveSubFormSheet')) {
                await window.renderFacultyLeaveSubForm();
            }
            const canvas = await _captureLeaveSubFormCanvas();
            const fileName = `${_getLeaveSubFormFileBase()}.png`;
            if (typeof canvas.toBlob === 'function') {
                await new Promise((resolve) => {
                    canvas.toBlob((blob) => {
                        _triggerBlobOrDataDownload(blob || canvas.toDataURL('image/png'), fileName);
                        resolve();
                    }, 'image/png', 1.0);
                });
            } else {
                _triggerBlobOrDataDownload(canvas.toDataURL('image/png'), fileName);
            }
            showToast('Image Downloaded', `Saved ${fileName}`, 'success');
        } catch (err) {
            console.error(err);
            alert('Failed to download Leave / Substitution Form image: ' + (err.message || err));
        }
    };

    window.downloadFacultySubFormPDF = async function () {
        if (currentUserRole !== 'FACULTY') return;
        try {
            if (!document.getElementById('facultyLeaveSubFormSheet')) {
                await window.renderFacultyLeaveSubForm();
            }
            const [canvas] = await Promise.all([
                _captureLeaveSubFormCanvas(),
                _ensureScriptLoaded('/js/vendor/jspdf.umd.min.js', () => Boolean(window.jspdf && window.jspdf.jsPDF))
            ]);
            const fileName = `${_getLeaveSubFormFileBase()}.pdf`;
            const JsPdfCtor = window.jspdf && window.jspdf.jsPDF ? window.jspdf.jsPDF : null;
            if (!JsPdfCtor) {
                window.printFacultySubForm();
                return;
            }
            const imgData = canvas.toDataURL('image/png', 1.0);
            const isLandscape = canvas.width > canvas.height * 1.15;
            const pdf = new JsPdfCtor({ orientation: isLandscape ? 'l' : 'p', unit: 'mm', format: 'a4' });
            const pageW = pdf.internal.pageSize.getWidth();
            const pageH = pdf.internal.pageSize.getHeight();
            const margin = 10;
            const maxW = pageW - margin * 2;
            const maxH = pageH - margin * 2;
            const ratio = Math.min(maxW / canvas.width, maxH / canvas.height);
            const drawW = canvas.width * ratio;
            const drawH = canvas.height * ratio;
            const offsetX = (pageW - drawW) / 2;
            pdf.addImage(imgData, 'PNG', offsetX, margin, drawW, drawH, undefined, 'FAST');
            pdf.save(fileName);
            showToast('PDF Downloaded', `Saved ${fileName}`, 'success');
        } catch (err) {
            console.error(err);
            alert('Failed to generate Leave / Substitution PDF: ' + (err.message || err));
        }
    };

    window.printFacultySubForm = async function () {
        if (currentUserRole !== 'FACULTY') return;
        const sheet = document.getElementById('facultyLeaveSubFormSheet');
        if (!sheet) return;
        const dataUrl = await _getBannerDataUrl().catch(() => null);
        const htmlClone = sheet.cloneNode(true);
        const logoImg = htmlClone.querySelector('#facultySubFormCollegeLogo');
        if (logoImg && dataUrl) logoImg.src = dataUrl;
        const win = window.open('', '_blank', 'width=1024,height=768');
        if (!win) {
            window.print();
            return;
        }
        win.document.write(`<!doctype html><html><head><base href="${window.location.origin}/"><title>Faculty Leave &amp; Substitution Form</title><style>body{margin:16px;font-family:Inter,Arial,sans-serif;background:#fff;color:#0f172a;}</style></head><body>${htmlClone.outerHTML}<script>window.onload=function(){window.print();};</script></body></html>`);
        win.document.close();
    };

    // Export internal test hooks for schema/rendering unit verification
    window._buildFacultyLeaveSubFormHtml = _buildLeaveSubFormHtml;
    window._getTimetableSlotMetaForSubForm = _getTimetableSlotMeta;

    // =========================================================
    // SUBSTITUTION & COVERAGE HISTORY (ADMIN + FACULTY VIEWS)
    // =========================================================
    function _teacherKey(t) {
        if (!t) return '';
        if (t.id != null && t.id !== '') return `ID:${t.id}`;
        if (t.employeeId) return `EMP:${String(t.employeeId).trim().toUpperCase()}`;
        return `NAME:${normalizeStaffCompare(_getFacultyDisplayName(t))}`;
    }

    function _doesRecordMatchTeacher(candidateName, teacher, fallbackName) {
        if (!candidateName) return false;
        if (teacher) {
            const tName = _getFacultyDisplayName(teacher);
            const rec = { name: tName, displayName: teacher.displayName || tName };
            if (typeof isMatchingFaculty === 'function' && isMatchingFaculty(candidateName, rec)) return true;
            const cLower = String(candidateName).trim().toLowerCase();
            if (teacher.employeeId && String(teacher.employeeId).trim().toLowerCase() === cLower) return true;
            if (teacher.user?.username && String(teacher.user.username).trim().toLowerCase() === cLower) return true;
        }
        if (fallbackName) {
            return normalizeStaffCompare(candidateName) === normalizeStaffCompare(fallbackName);
        }
        return false;
    }

    function _computeFacultyCoverageHistoryModel(params) {
        const {
            role,
            myTeacher,
            teachers,
            substitutionsList,
            coverageList,
            teacherEntries,
            allEntries,
            selectedFacultyKey = 'ALL',
            roleFilter = 'ALL',
            dateFilter = '',
            searchQuery = ''
        } = params;

        const isAdmin = role === 'ADMIN';
        const teacherList = Array.isArray(teachers) ? teachers : [];
        const subsList = Array.isArray(substitutionsList) ? substitutionsList : [];
        const queryLower = String(searchQuery || '').trim().toLowerCase();

        // Normalize every substitution record with timing, venue, subject, absent & substitute teacher metadata
        const normalizedRows = subsList.map(sub => {
            const pIdx = Number.isInteger(Number(sub.pIdx)) ? Number(sub.pIdx) : Number(sub.periodIndex);
            const absentTeacher = _findTeacherForForm(sub.originalFaculty, teacherList);
            const subTeacher = _findTeacherForForm(sub.substituteFaculty, teacherList);
            const meta = _getTimetableSlotMeta(sub, absentTeacher, coverageList, teacherEntries, allEntries);
            const sec = sub.sectionName || sub.section || '-';
            const weekday = sub.day || _formatWeekday(sub.date);
            const absentName = absentTeacher ? _getFacultyDisplayName(absentTeacher) : (sub.originalFaculty || '-');
            const subName = subTeacher ? _getFacultyDisplayName(subTeacher) : (sub.substituteFaculty || '-');

            return {
                id: sub.id || `${sub.date}_${sec}_${pIdx}`,
                date: sub.date || '',
                weekday,
                pIdx,
                periodLabel: Number.isInteger(pIdx) ? `Period ${pIdx + 1}` : '-',
                timing: meta.timing,
                section: sec,
                venue: meta.venue,
                subject: meta.subjectDisplay,
                absentTeacher,
                absentKey: absentTeacher ? _teacherKey(absentTeacher) : `NAME:${normalizeStaffCompare(absentName)}`,
                absentName,
                absentId: absentTeacher?.employeeId || '',
                subTeacher,
                subKey: subTeacher ? _teacherKey(subTeacher) : `NAME:${normalizeStaffCompare(subName)}`,
                subName,
                subId: subTeacher?.employeeId || '',
                subDesignation: subTeacher?.designation || '',
                subDept: subTeacher?.department?.code || subTeacher?.department?.name || '',
                reason: sub.reason || 'Substitution Arranged',
                assignedAt: sub.assignedAt || ''
            };
        }).sort((a, b) => {
            const dCmp = String(b.date).localeCompare(String(a.date));
            if (dCmp !== 0) return dCmp;
            return (b.pIdx || 0) - (a.pIdx || 0);
        });

        // Scope rows by role: FACULTY sees strictly their own records; ADMIN sees all (or selected faculty)
        const baseScopedRows = isAdmin
            ? normalizedRows
            : normalizedRows.filter(r =>
                _doesRecordMatchTeacher(r.subName, myTeacher, resolveLoggedInFacultyRecord()?.name) ||
                _doesRecordMatchTeacher(r.absentName, myTeacher, resolveLoggedInFacultyRecord()?.name)
            );

        // Apply Date filter to counts/details if specified
        const dateScopedRows = dateFilter
            ? baseScopedRows.filter(r => r.date === dateFilter)
            : baseScopedRows;

        // Build per-faculty summary
        const summaryMap = new Map();
        const ensureSummaryEntry = (key, teacherObj, fallbackName) => {
            if (!key) return null;
            if (!summaryMap.has(key)) {
                summaryMap.set(key, {
                    key,
                    teacher: teacherObj || null,
                    employeeId: teacherObj?.employeeId || '-',
                    name: teacherObj ? _getFacultyDisplayName(teacherObj) : (fallbackName || '-'),
                    designation: teacherObj?.designation || '-',
                    dept: teacherObj?.department?.code || teacherObj?.department?.name || '-',
                    coveredByCount: 0,
                    coveredForCount: 0,
                    totalCount: 0
                });
            }
            return summaryMap.get(key);
        };

        if (isAdmin) {
            teacherList.forEach(t => ensureSummaryEntry(_teacherKey(t), t, _getFacultyDisplayName(t)));
            dateScopedRows.forEach(r => {
                const subEntry = ensureSummaryEntry(r.subKey, r.subTeacher, r.subName);
                if (subEntry) { subEntry.coveredByCount++; subEntry.totalCount++; }
                const absEntry = ensureSummaryEntry(r.absentKey, r.absentTeacher, r.absentName);
                if (absEntry) {
                    absEntry.coveredForCount++;
                    if (!subEntry || subEntry.key !== absEntry.key) absEntry.totalCount++;
                }
            });
        } else if (myTeacher) {
            const myKey = _teacherKey(myTeacher);
            const myEntry = ensureSummaryEntry(myKey, myTeacher, _getFacultyDisplayName(myTeacher));
            dateScopedRows.forEach(r => {
                if (_doesRecordMatchTeacher(r.subName, myTeacher)) myEntry.coveredByCount++;
                if (_doesRecordMatchTeacher(r.absentName, myTeacher)) myEntry.coveredForCount++;
            });
            myEntry.totalCount = dateScopedRows.length;
        }

        let summaryRows = Array.from(summaryMap.values());
        if (isAdmin && selectedFacultyKey && selectedFacultyKey !== 'ALL') {
            summaryRows = summaryRows.filter(s => s.key === selectedFacultyKey);
        }
        if (queryLower && isAdmin) {
            summaryRows = summaryRows.filter(s =>
                s.name.toLowerCase().includes(queryLower) ||
                s.employeeId.toLowerCase().includes(queryLower) ||
                s.designation.toLowerCase().includes(queryLower) ||
                s.dept.toLowerCase().includes(queryLower) ||
                dateScopedRows.some(r =>
                    (r.subKey === s.key || r.absentKey === s.key) && (
                        r.section.toLowerCase().includes(queryLower) ||
                        r.venue.toLowerCase().includes(queryLower) ||
                        r.subject.toLowerCase().includes(queryLower)
                    )
                )
            );
        }
        summaryRows.sort((a, b) => (b.coveredByCount - a.coveredByCount) || (b.totalCount - a.totalCount) || a.name.localeCompare(b.name));

        // Filter detail rows by selected faculty (Admin), roleFilter, and searchQuery
        let detailRows = dateScopedRows;
        if (isAdmin && selectedFacultyKey && selectedFacultyKey !== 'ALL') {
            detailRows = detailRows.filter(r => {
                if (roleFilter === 'COVERED_BY') return r.subKey === selectedFacultyKey;
                if (roleFilter === 'COVERED_FOR') return r.absentKey === selectedFacultyKey;
                return r.subKey === selectedFacultyKey || r.absentKey === selectedFacultyKey;
            });
        } else if (!isAdmin && myTeacher) {
            if (roleFilter === 'COVERED_BY') detailRows = detailRows.filter(r => _doesRecordMatchTeacher(r.subName, myTeacher));
            else if (roleFilter === 'COVERED_FOR') detailRows = detailRows.filter(r => _doesRecordMatchTeacher(r.absentName, myTeacher));
        }

        if (queryLower) {
            detailRows = detailRows.filter(r =>
                r.date.toLowerCase().includes(queryLower) ||
                r.periodLabel.toLowerCase().includes(queryLower) ||
                r.section.toLowerCase().includes(queryLower) ||
                r.venue.toLowerCase().includes(queryLower) ||
                r.subject.toLowerCase().includes(queryLower) ||
                r.absentName.toLowerCase().includes(queryLower) ||
                r.subName.toLowerCase().includes(queryLower) ||
                r.reason.toLowerCase().includes(queryLower)
            );
        }

        return { summaryRows, detailRows, isAdmin };
    }

    window._computeFacultyCoverageHistoryModel = _computeFacultyCoverageHistoryModel;

    window.selectCoverageHistoryFaculty = function (facultyKey) {
        const sel = document.getElementById('covHistFacultyFilter');
        if (sel) sel.value = facultyKey || 'ALL';
        window.renderCoverageHistory?.();
    };

    window.renderCoverageHistory = async function () {
        if (currentUserRole !== 'ADMIN' && currentUserRole !== 'FACULTY') return;
        const summaryBody = document.getElementById('coverageHistorySummaryBody');
        const detailBody = document.getElementById('coverageHistoryDetailBody');
        const countBadge = document.getElementById('covHistDetailCountBadge');
        if (!summaryBody || !detailBody) return;

        let state = window._coverageHistoryCache;
        if (!state) {
            summaryBody.innerHTML = `<tr><td colspan="${currentUserRole === 'ADMIN' ? 8 : 7}" class="text-center text-muted py-3"><span class="spinner-border spinner-border-sm me-2"></span>Loading...</td></tr>`;
            state = await _loadLeaveSubFormData(todayDateStr());
            window._coverageHistoryCache = state;
        }

        const facSelect = document.getElementById('covHistFacultyFilter');
        if (facSelect && currentUserRole === 'ADMIN') {
            const prevVal = facSelect.value || 'ALL';
            const optsHtml = ['<option value="ALL">All Faculty</option>']
                .concat((state.teachers || [])
                    .slice()
                    .sort((a, b) => _getFacultyDisplayName(a).localeCompare(_getFacultyDisplayName(b)))
                    .map(t => `<option value="${escapeHtml(_teacherKey(t))}">${escapeHtml(_getFacultyDisplayName(t))}${t.employeeId ? ' (' + escapeHtml(t.employeeId) + ')' : ''}</option>`))
                .join('');
            facSelect.innerHTML = optsHtml;
            if (Array.from(facSelect.options).some(o => o.value === prevVal)) {
                facSelect.value = prevVal;
            }
        }

        const selectedFacultyKey = facSelect ? facSelect.value : 'ALL';
        const roleFilter = document.getElementById('covHistRoleFilter')?.value || 'ALL';
        const dateFilter = document.getElementById('covHistDateFilter')?.value || '';
        const searchQuery = document.getElementById('covHistSearchInput')?.value || '';

        const { summaryRows, detailRows, isAdmin } = _computeFacultyCoverageHistoryModel({
            role: currentUserRole,
            myTeacher: state.myTeacher,
            teachers: state.teachers,
            substitutionsList: state.substitutionsList,
            coverageList: state.coverageList,
            teacherEntries: state.teacherEntries,
            allEntries: state.allEntries,
            selectedFacultyKey,
            roleFilter,
            dateFilter,
            searchQuery
        });

        window._lastCoverageHistoryModel = { summaryRows, detailRows, isAdmin };

        if (summaryRows.length === 0) {
            summaryBody.innerHTML = `<tr><td colspan="${isAdmin ? 8 : 7}" class="text-center text-muted py-3">No faculty coverage summary found.</td></tr>`;
        } else {
            summaryBody.innerHTML = summaryRows.map(s => `
                <tr>
                    <td><code>${escapeHtml(s.employeeId)}</code></td>
                    <td class="fw-bold text-info">${escapeHtml(s.name)}</td>
                    <td>${escapeHtml(s.designation)}</td>
                    <td><span class="badge bg-secondary">${escapeHtml(s.dept)}</span></td>
                    <td class="text-center"><span class="badge bg-success fs-6 px-2">${s.coveredByCount}</span></td>
                    <td class="text-center"><span class="badge bg-warning text-dark px-2">${s.coveredForCount}</span></td>
                    <td class="text-center"><span class="badge bg-primary px-2">${s.totalCount}</span></td>
                    ${isAdmin ? `<td class="text-center"><button type="button" class="btn btn-xs btn-outline-info py-0 px-2" onclick="window.selectCoverageHistoryFaculty('${escapeHtml(s.key)}')">View</button></td>` : ''}
                </tr>
            `).join('');
        }

        if (countBadge) countBadge.innerText = `${detailRows.length} record(s)`;

        if (detailRows.length === 0) {
            detailBody.innerHTML = '<tr><td colspan="8" class="text-center text-muted py-3">No substitution history records found for the selected filter.</td></tr>';
        } else {
            detailBody.innerHTML = detailRows.map(r => {
                let roleTag = '';
                if (!isAdmin && state.myTeacher) {
                    const iCovered = _doesRecordMatchTeacher(r.subName, state.myTeacher);
                    const wasCoveredForMe = _doesRecordMatchTeacher(r.absentName, state.myTeacher);
                    if (iCovered) roleTag = '<div><span class="badge bg-success mt-1">Covered By Me</span></div>';
                    else if (wasCoveredForMe) roleTag = '<div><span class="badge bg-warning text-dark mt-1">Covered For Me</span></div>';
                }
                const absLabel = r.absentId ? `${r.absentName} (${r.absentId})` : r.absentName;
                const subMeta = [r.subDesignation, r.subDept].filter(Boolean).join(', ');
                const subLabel = subMeta ? `${r.subName} (${subMeta})` : r.subName;
                return `
                    <tr>
                        <td class="text-nowrap">${escapeHtml(r.date)}${r.weekday ? `<br><small class="text-muted">${escapeHtml(r.weekday)}</small>` : ''}</td>
                        <td class="text-nowrap"><strong>${escapeHtml(r.periodLabel)}</strong><br><small class="text-info">${escapeHtml(r.timing)}</small></td>
                        <td><span class="badge bg-secondary">${escapeHtml(r.section)}</span></td>
                        <td>${escapeHtml(r.venue)}</td>
                        <td>${escapeHtml(r.subject)}</td>
                        <td>${escapeHtml(absLabel)}</td>
                        <td class="text-success fw-semibold">${escapeHtml(subLabel)}</td>
                        <td>${escapeHtml(r.reason)}${roleTag}</td>
                    </tr>
                `;
            }).join('');
        }
    };

    window.openCoverageHistoryModal = async function (options = {}) {
        if (currentUserRole !== 'ADMIN' && currentUserRole !== 'FACULTY') {
            alert('Access denied. Only Admin and Faculty can view substitution coverage history.');
            return;
        }
        if (!options.keepOpen) {
            const modalEl = document.getElementById('facultyCoverageHistoryModal');
            if (modalEl) bootstrap.Modal.getOrCreateInstance(modalEl).show();
        }
        const summaryBody = document.getElementById('coverageHistorySummaryBody');
        const detailBody = document.getElementById('coverageHistoryDetailBody');
        if (summaryBody) summaryBody.innerHTML = `<tr><td colspan="${currentUserRole === 'ADMIN' ? 8 : 7}" class="text-center text-muted py-3"><span class="spinner-border spinner-border-sm me-2"></span>Loading coverage history...</td></tr>`;
        if (detailBody) detailBody.innerHTML = '<tr><td colspan="8" class="text-center text-muted py-3"><span class="spinner-border spinner-border-sm me-2"></span>Loading details...</td></tr>';

        const state = await _loadLeaveSubFormData(todayDateStr());
        window._coverageHistoryCache = state;
        await window.renderCoverageHistory();
    };

    window.refreshCoverageHistoryIfOpen = async function () {
        if (currentUserRole !== 'ADMIN' && currentUserRole !== 'FACULTY') return;
        const modalEl = document.getElementById('facultyCoverageHistoryModal');
        if (modalEl && modalEl.classList.contains('show')) {
            const state = await _loadLeaveSubFormData(todayDateStr());
            window._coverageHistoryCache = state;
            await window.renderCoverageHistory();
        } else {
            window._coverageHistoryCache = null;
        }
    };

    window.downloadCoverageHistoryExcel = function () {
        if (currentUserRole !== 'ADMIN' && currentUserRole !== 'FACULTY') return;
        const model = window._lastCoverageHistoryModel;
        if (!model || !Array.isArray(model.detailRows)) {
            alert('Please wait for coverage history to load first.');
            return;
        }
        const headers = ['Date', 'Day', 'Period', 'Timings', 'Class / Section', 'Venue', 'Subject', 'Absent Faculty', 'Handled By (Substitute Faculty)', 'Reason'];
        const rows = model.detailRows.map(r => ({
            'Date': r.date || '',
            'Day': r.weekday || '',
            'Period': r.periodLabel || '',
            'Timings': r.timing || '',
            'Class / Section': r.section || '',
            'Venue': r.venue || '',
            'Subject': r.subject || '',
            'Absent Faculty': r.absentId ? `${r.absentName} (${r.absentId})` : r.absentName,
            'Handled By (Substitute Faculty)': r.subName || '',
            'Reason': r.reason || ''
        }));
        window._exportRowsToExcel(headers, rows, 'Coverage History', 'faculty_coverage_history', 'coverage history record(s)');
    };
})();