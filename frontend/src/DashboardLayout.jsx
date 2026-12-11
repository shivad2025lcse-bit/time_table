import React, { useEffect, useState } from "react";
import { useLocation } from "react-router-dom";
import "./index.css";

const EXPECTED_LEGACY_VER = "80";

export default function DashboardLayout() {
    const location = useLocation();
    const isLoginPage = location.pathname === "/login" || location.pathname === "/";
    const isAdmin = location.pathname === "/admin";
    const isStudent = location.pathname === "/student";
    const isFaculty = location.pathname === "/faculty";
    const [isSidebarOpen, setIsSidebarOpen] = useState(window.innerWidth > 992);

    useEffect(() => {
        window.openLoginForm = window.openLoginForm || ((role) => {
            const normalizedRole = String(role || "STUDENT").toUpperCase();
            const configs = {
                STUDENT: { title: "Student Login", hint: "Student username is your Register Number.", icon: "fa-user-graduate", example: "25cs303" },
                FACULTY: { title: "Faculty Login", hint: "Enter the username provided by the Administrator.", icon: "fa-chalkboard-user", example: "fkeerj012345" },
                ADMIN: { title: "Admin Login", hint: "Enter the Administrator username and password.", icon: "fa-user-shield", example: "shiva25012007" }
            };
            const config = configs[normalizedRole] || configs.STUDENT;
            window._selectedLoginRole = normalizedRole;

            const roleInput = document.getElementById("selectedLoginRole");
            if (roleInput) roleInput.value = normalizedRole;
            const roleBadge = document.getElementById("loginRoleBadge");
            if (roleBadge) roleBadge.innerText = normalizedRole;
            const title = document.getElementById("loginTitle");
            if (title) title.innerText = config.title;
            const hint = document.getElementById("loginHint");
            if (hint) hint.innerText = config.hint;
            const username = document.getElementById("loginUsername");
            if (username) {
                username.placeholder = config.example;
                username.focus();
            }
            const icon = document.getElementById("loginIcon");
            if (icon) icon.innerHTML = `<i class="fa-solid ${config.icon}"></i>`;

            document.getElementById("roleSelection")?.classList.add("login-hidden");
            document.getElementById("loginFormPanel")?.classList.remove("login-hidden");
        });

        window.backToRoleSelection = window.backToRoleSelection || (() => {
            window._selectedLoginRole = null;
            document.getElementById("loginFormPanel")?.classList.add("login-hidden");
            document.getElementById("roleSelection")?.classList.remove("login-hidden");
            document.getElementById("roleLoginForm")?.reset();
        });

        window.toggleLoginPassword = window.toggleLoginPassword || (() => {
            const input = document.getElementById("loginPassword");
            const icon = document.getElementById("loginPasswordEye");
            if (!input) return;
            input.type = input.type === "password" ? "text" : "password";
            if (icon) icon.className = input.type === "password" ? "fa-solid fa-eye" : "fa-solid fa-eye-slash";
        });

        window.logoutUser = window.logoutUser || (() => {
            try {
                localStorage.removeItem("sece_logged_in_user");
                localStorage.removeItem("sece_logged_in_role");
                localStorage.removeItem("jwt_token");
                localStorage.removeItem("user_info");
                localStorage.removeItem("sece_last_viewed_section");
                localStorage.removeItem("sece_last_viewed_dept");
            } catch (_) { }
            window.currentUserRole = null;
            window.location.assign("/login");
        });

        window.handleRoleLogin = window.handleRoleLogin || (async (event) => {
            event.preventEvent?.();
            event.preventDefault();

            const role = (window._selectedLoginRole || document.getElementById("selectedLoginRole")?.value || "STUDENT").toUpperCase();
            const username = document.getElementById("loginUsername")?.value.trim();
            const password = document.getElementById("loginPassword")?.value;
            const loginButton = document.getElementById("roleLoginBtn");
            const banner = document.getElementById("loginErrorBanner");

            if (!username || !password) {
                if (banner) {
                    banner.textContent = "Please enter your username and password.";
                    banner.classList.remove("d-none");
                }
                return;
            }

            if (loginButton) {
                loginButton.disabled = true;
                loginButton.innerHTML = '<span class="spinner-border spinner-border-sm me-1"></span> Logging in...';
            }
            if (banner) {
                banner.textContent = "";
                banner.classList.add("d-none");
            }

            const candidates = [password];

            let result = null;
            let lastStatus = 0;
            for (const candidate of [...new Set(candidates)]) {
                try {
                    const response = await fetch("/api/auth/login", {
                        method: "POST",
                        headers: { "Content-Type": "application/json" },
                        body: JSON.stringify({ username, password: candidate })
                    });
                    lastStatus = response.status;
                    if (response.ok) {
                        result = await response.json();
                        break;
                    }
                } catch (error) {
                    console.warn("Login request failed", error);
                }
            }

            if (loginButton) {
                loginButton.disabled = false;
                loginButton.innerHTML = '<i class="fa-solid fa-right-to-bracket me-1"></i> Login';
            }

            if (!result) {
                const message = lastStatus === 0
                    ? "Cannot reach the login server. Please wait a moment and try again."
                    : "Invalid username or password.";
                if (banner) {
                    banner.textContent = message;
                    banner.classList.remove("d-none");
                }
                return;
            }

            const actualRole = String(result.role || "").replace("ROLE_", "").toUpperCase();
            if (actualRole && actualRole !== role) {
                if (banner) {
                    banner.textContent = `This account has ${actualRole} access. Please use the ${actualRole} login card.`;
                    banner.classList.remove("d-none");
                }
                return;
            }

            localStorage.setItem("jwt_token", result.token);
            localStorage.setItem("user_info", JSON.stringify(result));
            localStorage.setItem("sece_logged_in_user", result.username || username);
            localStorage.setItem("sece_logged_in_role", role);
            window.location.assign(role === "ADMIN" ? "/admin" : role === "FACULTY" ? "/faculty" : "/student");
        });

        // Guard against double-injection: React 19 StrictMode double-fires
        // effects in dev, and every route ("/login", "/admin", "/faculty",
        // "/student") mounts this same component, so without this flag these
        // legacy scripts (which declare top-level let/const globals) get
        // re-executed and throw "Identifier has already been declared",
        // which silently breaks every window.* handler used below.
        const existingAppScript = document.querySelector('script[src*="/js/frontend_app.js"]');
        if (window.__seceLegacyScriptsLoaded && existingAppScript && !existingAppScript.src.includes("?v=" + EXPECTED_LEGACY_VER)) {
            window.location.reload();
            return;
        }
        if (window.__seceLegacyScriptsLoaded) {
            return;
        }
        window.__seceLegacyScriptsLoaded = true;
        const scripts = ["/js/theme.js", "/js/app.js", "/js/timetable.js", `/js/frontend_app.js?v=${EXPECTED_LEGACY_VER}`, "/js/charts.js", "/js/reports.js", "/js/quiz.js?v=6", "/js/temp_timetable.js?v=1"];
        scripts.forEach(src => {
            const script = document.createElement("script");
            script.src = src + (src.includes("?") ? "&" : "?") + "t=" + new Date().getTime();
            script.async = false;
            document.body.appendChild(script);
        });
    }, []);

    useEffect(() => {
        const existingAppScript = document.querySelector('script[src*="/js/frontend_app.js"]');
        if (existingAppScript && !existingAppScript.src.includes("?v=" + EXPECTED_LEGACY_VER)) {
            window.location.reload();
        }
    });

    useEffect(() => {
        // When the React route changes, wait for DOM update and then trigger legacy rendering scripts
        const timer = setTimeout(() => {
            const routeRole = isAdmin ? "ADMIN" : isFaculty ? "FACULTY" : isStudent ? "STUDENT" : null;
            if (routeRole) {
                window.currentUserRole = routeRole;
                const bannerText = document.getElementById("roleBannerText");
                if (bannerText) {
                    if (routeRole === "ADMIN") {
                        bannerText.innerHTML = "Logged in as <strong>ADMIN</strong>. Full permission enabled: Edit periods and manage subjects/classes/venues.";
                    } else if (routeRole === "FACULTY") {
                        bannerText.innerHTML = "Logged in as <strong>FACULTY</strong>. You have period editing privileges and Class Advisor access where assigned.";
                    } else {
                        bannerText.innerHTML = "Logged in as <strong>STUDENT</strong>. View mode active. Timetable and notification access enabled.";
                    }
                }
            }

            if (window.renderStaffAvailability) window.renderStaffAvailability();
            if (window.renderEnrolledStudentsRoster) window.renderEnrolledStudentsRoster();
            if (window.renderFacultyPersonalTT) window.renderFacultyPersonalTT();

            // Re-apply login session so timetable and roles load correctly
            if (typeof window.applyTheme === 'function') {
                window.applyTheme(localStorage.getItem('sece_theme') || 'dark');
            }
            if (location.pathname !== '/login' && location.pathname !== '/') {
                if (typeof window.restoreLoginSession === 'function') {
                    window.restoreLoginSession();
                } else if (typeof window.switchRole === 'function') {
                    const role = localStorage.getItem('sece_logged_in_role') || (location.pathname === '/admin' ? 'ADMIN' : location.pathname === '/faculty' ? 'FACULTY' : 'STUDENT');
                    window.switchRole(role, true);
                }
            }
        }, 600);
        return () => clearTimeout(timer);
    }, [location.pathname]);

    return (
        <>



            <section id="loginScreen" style={{ display: isLoginPage ? "flex" : "none" }}>
                <div className="login-shell">
                    <div className="login-split-layout">
                        <div className="login-brand login-brand-panel">
                            <div className="login-brand-top">
                                <div className="login-logo-crest">
                                    <img
                                        src="/images/sece-logo.png"
                                        alt="SECE Logo"
                                        className="login-logo-img"
                                    />
                                </div>
                                <span className="login-eyebrow">Academic Portal &bull; Coimbatore</span>
                                <h1 className="login-college-title mb-2">SRI ESHWAR COLLEGE OF ENGINEERING</h1>
                                <p className="login-college-subtitle mb-0">Smart Class &amp; Timetable Scheduler</p>
                            </div>

                            <div className="login-brand-footer">
                                <button type="button" className="btn btn-outline-info btn-sm rounded-pill px-4 fw-semibold" onClick={() => window.openShareAppModal && window.openShareAppModal()}>
                                    <i className="fa-solid fa-share-nodes me-2"></i> Share App
                                </button>
                            </div>
                        </div>

                        <div className="login-right-panel">
                            <div id="roleSelection">
                                <div className="login-panel-header mb-4">
                                    <span className="login-step-badge">Portal Sign In</span>
                                    <h2 className="h4 fw-bold text-white mt-2 mb-1">Select Login Type</h2>
                                    <p className="small text-muted mb-0">Choose your account role before entering your credentials.</p>
                                </div>
                                <div className="login-role-grid">
                                    <div className="login-role-card student" onClick={() => window.openLoginForm('STUDENT')} >
                                        <div className="login-role-icon"><i className="fa-solid fa-user-graduate"></i></div>
                                        <div className="login-role-body">
                                            <h3 className="h5 text-white mb-1">Student Login</h3>
                                            <p className="small text-muted mb-0">View timetable, quizzes &amp; student notifications</p>
                                        </div>
                                        <button type="button" className="btn btn-success login-role-cta">
                                            Continue as Student <i className="fa-solid fa-arrow-right ms-1"></i>
                                        </button>
                                    </div>
                                    <div className="login-role-card faculty" onClick={() => window.openLoginForm('FACULTY')} >
                                        <div className="login-role-icon"><i className="fa-solid fa-chalkboard-user"></i></div>
                                        <div className="login-role-body">
                                            <h3 className="h5 text-white mb-1">Faculty Login</h3>
                                            <p className="small text-muted mb-0">Manage periods, leaves, substitutions &amp; classes</p>
                                        </div>
                                        <button type="button" className="btn btn-warning login-role-cta">
                                            Continue as Faculty <i className="fa-solid fa-arrow-right ms-1"></i>
                                        </button>
                                    </div>
                                    <div className="login-role-card admin" onClick={() => window.openLoginForm('ADMIN')} >
                                        <div className="login-role-icon"><i className="fa-solid fa-user-shield"></i></div>
                                        <div className="login-role-body">
                                            <h3 className="h5 text-white mb-1">Admin Login</h3>
                                            <p className="small text-muted mb-0">Full timetable, approvals, calendar &amp; roster control</p>
                                        </div>
                                        <button type="button" className="btn btn-danger login-role-cta">
                                            Continue as Admin <i className="fa-solid fa-arrow-right ms-1"></i>
                                        </button>
                                    </div>
                                </div>
                            </div>


                            <div id="loginFormPanel" className="login-form-card login-hidden">
                                <div className="d-flex justify-content-between align-items-center mb-3">
                                    <button type="button" className="btn btn-sm btn-outline-light login-back" onClick={() => window.backToRoleSelection()} >
                                        <i className="fa-solid fa-arrow-left me-1"></i> Back
                                    </button>
                                    <span id="loginRoleBadge" className="badge bg-primary">STUDENT</span>
                                </div>

                                <div className="text-center mb-4">
                                    <div id="loginIcon" className="login-role-icon mx-auto mb-3">
                                        <i className="fa-solid fa-user-graduate"></i>
                                    </div>
                                    <h2 id="loginTitle" className="h4 fw-bold text-white">Student Login</h2>
                                    <p id="loginHint" className="small text-muted mb-0">Username = role letter + first 4 letters of first name + last-name initial + 012345</p>
                                </div>

                                <form id="roleLoginForm" onSubmit={(event) => {
                                    event.preventDefault();
                                    if (typeof window.handleRoleLogin === "function") {
                                        window.handleRoleLogin(event);
                                    }
                                }}>
                                    <input type="hidden" id="selectedLoginRole" defaultValue="STUDENT" />

                                    <div className="mb-3">
                                        <label className="form-label small text-white fw-semibold">Username</label>
                                        <input type="text" id="loginUsername"
                                            className="form-control bg-dark text-white border-secondary"
                                            autoComplete="username" pattern="[a-zA-Z0-9]+"
                                            onInput={(e) => e.target.value = e.target.value.replace(/[^a-zA-Z0-9]/g, '')} required />
                                        <div id="usernameRule" className="form-text text-muted">
                                            Example: sarjuk23 — letters and numbers only
                                        </div>
                                    </div>

                                    <div className="mb-3">
                                        <label className="form-label small text-white fw-semibold">Password</label>
                                        <div className="password-wrap">
                                            <input type="password" id="loginPassword"
                                                className="form-control bg-dark text-white border-secondary pe-5"
                                                autoComplete="current-password" pattern="[a-zA-Z0-9]+"
                                                onInput={(e) => e.target.value = e.target.value.replace(/[^a-zA-Z0-9]/g, '')} required />
                                            <button type="button" className="toggle-password" onClick={() => window.toggleLoginPassword()} >
                                                <i className="fa-solid fa-eye" id="loginPasswordEye"></i>
                                            </button>
                                        </div>
                                        <div id="loginPasswordHint" className="form-text text-muted">Enter your password. Initial password for Faculty/Admin is <code>password123</code>.</div>
                                    </div>

                                    <div id="loginErrorBanner" className="alert alert-danger py-2 px-3 small mb-3 d-none" role="alert"></div>

                                    <button type="submit" id="roleLoginBtn" className="btn btn-primary w-100 fw-bold py-2">
                                        <i className="fa-solid fa-right-to-bracket me-1"></i> Login
                                    </button>

                                    <button type="button" className="btn btn-link text-warning w-100 mt-2"
                                        onClick={() => window.openForgotPasswordForLogin()} >
                                        <i className="fa-solid fa-key me-1"></i> Forgot Password?
                                    </button>
                                </form>
                            </div>
                        </div>
                    </div>
                </div>
            </section>



            <div id="applicationShell" className="app-shell" style={{ display: isLoginPage ? "none" : "flex" }}>
                <header className="inst-header no-print flex-shrink-0" style={{ zIndex: 1050, backgroundColor: 'var(--sece-bg, #0b0f17)', borderBottom: '1px solid rgba(255,255,255,0.1)', height: '60px' }}>
                    <div className="container-fluid px-3 h-100">
                        <div className="d-flex align-items-center justify-content-between h-100">
                            <div className="d-flex align-items-center gap-3">
                                <button className="btn btn-sm text-white fs-5 border-0 px-2 shadow-none" onClick={() => setIsSidebarOpen(!isSidebarOpen)}>
                                    <i className="fa-solid fa-bars"></i>
                                </button>
                                <div className="d-flex align-items-center gap-2">
                                    <img src="/images/sece-logo.png" alt="SECE Logo" style={{ width: "40px", height: "40px", objectFit: "contain" }} className="d-none d-sm-block" />
                                    <h1 className="h6 mb-0 fw-bold text-white tracking-tight d-none d-sm-block">Smart Class and Timetable Scheduler</h1>
                                    <h1 className="h6 mb-0 fw-bold text-white tracking-tight d-block d-sm-none">Timetable Scheduler</h1>
                                </div>
                            </div>

                            <div className="d-flex align-items-center gap-2 gap-md-3">
                                <button className="btn btn-sm text-warning fs-5 border-0 px-2 shadow-none position-relative" type="button" data-bs-toggle="modal" data-bs-target={isAdmin || isFaculty ? "#adminAbsentNotifModal" : "#studentDayNotificationModal"} onClick={() => { if (isAdmin || isFaculty) { window.renderAdminLeaveNotifications?.(); } else { window.renderPeriodNotifications?.(); } }}>
                                    <i className="fa-solid fa-bell"></i>
                                    <span id="headerNotifBadge" className="position-absolute top-0 start-100 translate-middle badge rounded-pill bg-danger" style={{ fontSize: '0.65rem', display: 'none' }}>0</span>
                                </button>

                                <div className="dropdown">
                                    <button className="btn btn-sm border-0 dropdown-toggle d-flex align-items-center gap-2 shadow-none px-2" type="button" data-bs-toggle="dropdown" aria-expanded="false" style={{ background: 'transparent' }}>
                                        <i className="fa-solid fa-circle-user fs-4 text-info"></i>
                                        <span id="loggedInUsernameLabel" className="d-none d-md-block text-white small fw-bold"></span>
                                    </button>
                                    <ul className="dropdown-menu dropdown-menu-dark dropdown-menu-end shadow border-secondary" style={{ minWidth: '220px' }}>
                                        <li className="px-3 py-2">
                                            <div className="small text-muted mb-1">Role</div>
                                            <div className="fw-bold text-white">{isAdmin ? 'ADMIN' : isFaculty ? 'FACULTY' : 'STUDENT'}</div>
                                        </li>
                                        <li><hr className="dropdown-divider border-secondary" /></li>
                                        <li>
                                            <button className="dropdown-item py-2 d-flex align-items-center gap-2" onClick={() => {
                                                if (isAdmin) {
                                                    // Add admin profile if needed
                                                } else if (isFaculty) {
                                                    window.openFacultyProfileModal && window.openFacultyProfileModal();
                                                } else if (isStudent) {
                                                    window.openStudentProfileModal && window.openStudentProfileModal();
                                                }
                                            }}>
                                                <i className="fa-solid fa-user text-info"></i> My Profile
                                            </button>
                                        </li>
                                        <li>
                                            <button className="dropdown-item py-2 d-flex align-items-center gap-2" data-bs-toggle="modal" data-bs-target="#changePasswordModal">
                                                <i className="fa-solid fa-lock text-warning"></i> Change Password
                                            </button>
                                        </li>
                                        <li>
                                            <button className="dropdown-item py-2 d-flex align-items-center gap-2" data-bs-toggle="modal" data-bs-target={isAdmin || isFaculty ? "#adminAbsentNotifModal" : "#studentDayNotificationModal"} onClick={() => { if (isAdmin || isFaculty) { window.renderAdminLeaveNotifications?.(); } else { window.renderPeriodNotifications?.(); } }}>
                                                <i className="fa-solid fa-bell text-success"></i> Notifications
                                            </button>
                                        </li>
                                        <li>
                                            <button className="dropdown-item py-2 d-flex align-items-center gap-2" data-bs-toggle="modal" data-bs-target="#emailVerificationModal" onClick={() => window.openEmailVerificationModal?.()}>
                                                <i className="fa-solid fa-envelope-circle-check text-info"></i> Email Alerts (OTP)
                                            </button>
                                        </li>
                                        <li><hr className="dropdown-divider border-secondary" /></li>
                                        <li>
                                            <button className="dropdown-item py-2 text-danger d-flex align-items-center gap-2" onClick={() => window.logoutUser?.()}>
                                                <i className="fa-solid fa-right-from-bracket"></i> Logout
                                            </button>
                                        </li>
                                    </ul>
                                </div>
                                <button
                                    id="themeToggleBtn"
                                    className="btn btn-sm btn-outline-warning d-flex align-items-center gap-1 ms-1"
                                    type="button"
                                    title="Switch Light / Dark Theme"
                                    onClick={() => window.toggleTheme?.()}
                                >
                                    <i id="themeIcon" className="fa-solid fa-sun"></i>
                                    <span id="themeToggleLabel" className="d-none d-md-block">Light</span>
                                </button>
                                {!isStudent && (
                                    <button className="btn btn-sm btn-outline-danger d-flex align-items-center gap-1 ms-1 ms-md-2" type="button" onClick={() => window.logoutUser?.()}>
                                        <i className="fa-solid fa-right-from-bracket"></i> <span className="d-none d-md-block">Logout</span>
                                    </button>
                                )}
                            </div>
                        </div>
                    </div>
                </header>

                <div id="announcementTickerContainer" className="w-100 bg-success text-white py-1 marquee-l2r-container no-print flex-shrink-0" style={{ borderBottom: "2px solid #198754", zIndex: 1040, position: 'relative' }}>
                    <div id="announcementMarquee" className="marquee-l2r-content mb-0 fw-bold fs-6" style={{ letterSpacing: "0.5px" }}></div>
                </div>

                <div className="app-layout">
                    {/* Sidebar Drawer / Menu */}
                    <aside className={`app-sidebar no-print d-flex flex-column p-3 ${isSidebarOpen ? 'open-mobile' : 'closed-desktop'}`}>
                        <div className="text-muted text-uppercase small fw-bold mb-3 px-2 flex-shrink-0" style={{ letterSpacing: '1px' }}>Navigation</div>
                        <nav className="d-flex flex-column gap-2 flex-shrink-0">
                            {isAdmin && (
                                <>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#manageStudentsModal" onClick={() => { window.openManageStudentsModal?.(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-users fa-fw me-3" style={{ color: '#a855f7' }}></i> Add Students
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#manageAnnouncementsModal" onClick={() => { window.renderManageAnnouncementsList && window.renderManageAnnouncementsList(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-bullhorn fa-fw me-3 text-success"></i> Announcements
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#manageClassAdvisorsModal" onClick={() => { window.renderManageClassAdvisors && window.renderManageClassAdvisors(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-user-tie fa-fw me-3 text-warning"></i> Manage Class Advisors
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#manageRosterModal" onClick={() => { window.openManageStudentsModal?.(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-users-gear fa-fw me-3" style={{ color: 'var(--sece-indigo)' }}></i> Manage Roster
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#adminAbsentNotifModal" onClick={() => { window.renderAdminLeaveNotifications?.(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-bell fa-fw me-3 text-warning"></i> Notifications
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#adminViewFacultyModal" onClick={() => window.innerWidth <= 992 && setIsSidebarOpen(false)}>
                                        <i className="fa-solid fa-address-card fa-fw me-3 text-info"></i> View Faculty Details
                                    </button>
                                    <button id="adminCoverageHistoryNavBtn" className="sidebar-nav-link" onClick={() => { window.openCoverageHistoryModal && window.openCoverageHistoryModal(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-clock-rotate-left fa-fw me-3 text-warning"></i> Coverage History
                                    </button>
                                    <button id="adminApproveLeavesNavBtn" className="sidebar-nav-link" onClick={() => { window.openAdminLeaveApprovalModal && window.openAdminLeaveApprovalModal(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-clipboard-check fa-fw me-3 text-success"></i> Approve Faculty Leaves{' '}
                                        <span id="adminPendingLeaveNavBadge" className="badge bg-danger ms-auto d-none">0</span>
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#adminFacultyTimetableModal" onClick={() => { if (typeof window.openAdminFacultyTimetableModal === 'function') { window.openAdminFacultyTimetableModal(); } else { window.location.reload(); } if (window.innerWidth <= 992) setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-calendar-week fa-fw me-3 text-primary"></i> View Faculty Timetable
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#adminUploadAssignTtModal" onClick={() => { if (typeof window.openUploadAssignTtModal === 'function') { window.openUploadAssignTtModal(); } else { window.location.reload(); } if (window.innerWidth <= 992) setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-file-arrow-up fa-fw me-3 text-info"></i> Upload &amp; Assign Class TT
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#adminViewStudentTtModal" onClick={() => { if (typeof window.openAdminViewStudentTtModal === 'function') { window.openAdminViewStudentTtModal(); } else { window.location.reload(); } if (window.innerWidth <= 992) setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-table-cells fa-fw me-3 text-success"></i> View Student Timetable
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#emailVerificationModal" onClick={() => { window.openEmailVerificationModal?.(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-envelope-circle-check fa-fw me-3 text-info"></i> Email Alerts (OTP)
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#adminQuizAccessModal" onClick={() => { window.openAdminQuizAccessModal?.(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-toggle-on fa-fw me-3 text-warning"></i> Quiz Access Control
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#publishClassFilesModal" onClick={() => { window.openPublishClassFilesModal?.(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-file-arrow-up fa-fw me-3 text-info"></i> Publish Files to Students
                                    </button>
                                    <button id="adminAcademicCalendarNavBtn" className="sidebar-nav-link" onClick={() => { window.openAcademicCalendarModal && window.openAcademicCalendarModal(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-calendar-days fa-fw me-3 text-info"></i> Academic Calendar
                                    </button>
                                </>
                            )}

                            {isFaculty && (
                                <>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#manageStudentsModal" onClick={() => { window.openManageStudentsModal?.(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-users fa-fw me-3" style={{ color: '#a855f7' }}></i> Add Students
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#manageAnnouncementsModal" onClick={() => { window.renderManageAnnouncementsList && window.renderManageAnnouncementsList(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-bullhorn fa-fw me-3 text-success"></i> Announcements
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#assignTaskModal" onClick={() => { window.renderAssignTaskList && window.renderAssignTaskList(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-list-check fa-fw me-3 text-primary"></i> Assign Task
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#substitutionModal" onClick={() => { window.initSubstitutionModal && window.initSubstitutionModal(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-people-arrows fa-fw me-3 text-info"></i> Availability / Sub
                                    </button>
                                    <button id="facultyLeaveSubFormNavBtn" className="sidebar-nav-link" onClick={() => { window.openFacultyLeaveSubFormModal && window.openFacultyLeaveSubFormModal(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-file-contract fa-fw me-3 text-warning"></i> Leave / Sub Form
                                    </button>
                                    <button id="facultyCoverageHistoryNavBtn" className="sidebar-nav-link" onClick={() => { window.openCoverageHistoryModal && window.openCoverageHistoryModal(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-clock-rotate-left fa-fw me-3 text-info"></i> Coverage History
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#viewSectionsModal" onClick={() => { window.renderSectionsList && window.renderSectionsList(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-school fa-fw me-3 text-success"></i> Classes
                                    </button>
                                    <button className="sidebar-nav-link" onClick={() => { window.openFacultyQuizModal && window.openFacultyQuizModal(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-clipboard-question fa-fw me-3 text-danger"></i> Manage Quizzes
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#adminAbsentNotifModal" onClick={() => { window.renderAdminLeaveNotifications?.(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-bell fa-fw me-3 text-warning"></i> Notifications
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#myTimetableModal" onClick={() => { window.renderMyTimetable && window.renderMyTimetable(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-regular fa-calendar fa-fw me-3 text-primary"></i> Timetable
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#adminUploadAssignTtModal" onClick={() => { window.openUploadAssignTtModal && window.openUploadAssignTtModal(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-file-arrow-up fa-fw me-3 text-info"></i> Upload &amp; Assign Class TT
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#adminViewEditTimetableModal" onClick={() => { window.initAdminViewEditTimetableModal && window.initAdminViewEditTimetableModal(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-users-rectangle fa-fw me-3 text-primary"></i> View Timetable
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#emailVerificationModal" onClick={() => { window.openEmailVerificationModal?.(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-envelope-circle-check fa-fw me-3 text-info"></i> Email Alerts (OTP)
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#publishClassFilesModal" onClick={() => { window.openPublishClassFilesModal?.(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-file-arrow-up fa-fw me-3 text-info"></i> Publish Files to Students
                                    </button>
                                    <button id="facultyAcademicCalendarNavBtn" className="sidebar-nav-link" onClick={() => { window.openAcademicCalendarModal && window.openAcademicCalendarModal(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-calendar-days fa-fw me-3 text-info"></i> Academic Calendar
                                    </button>

                                    <div className="mt-2 pt-2 border-top border-secondary">
                                        <button type="button" className="sidebar-nav-link text-warning" onClick={() => { window.openClassAdvisorViewEntry?.(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                            <i className="fa-solid fa-user-tie fa-fw me-3 text-warning"></i> Class Advisor View
                                        </button>
                                    </div>
                                </>
                            )}

                            {isStudent && (
                                <>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#studentTasksModal" onClick={() => { window.renderStudentTasks && window.renderStudentTasks(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-list-check fa-fw me-3 text-warning"></i> My Class Tasks
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#studentDayNotificationModal" onClick={() => window.innerWidth <= 992 && setIsSidebarOpen(false)}>
                                        <i className="fa-solid fa-bell fa-fw me-3 text-warning"></i> Period Notifications
                                    </button>
                                    <button id="studentQuizHistoryNavBtn" className="sidebar-nav-link" onClick={() => { window.openStudentQuizHistoryModal && window.openStudentQuizHistoryModal(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-clock-rotate-left fa-fw me-3 text-info"></i> Quiz History
                                    </button>
                                    <button id="studentTakeQuizNavBtn" className="sidebar-nav-link" onClick={() => { window.openStudentQuizModal && window.openStudentQuizModal(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-pen-to-square fa-fw me-3 text-danger"></i> Take Quiz
                                    </button>
                                    <button className="sidebar-nav-link" onClick={() => { window.showTtPopup && window.showTtPopup(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-regular fa-calendar fa-fw me-3 text-primary"></i> Timetable
                                    </button>
                                    <button id="studentAcademicCalendarNavBtn" className="sidebar-nav-link" onClick={() => { window.openAcademicCalendarModal && window.openAcademicCalendarModal(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-calendar-days fa-fw me-3 text-info"></i> Academic Calendar
                                    </button>
                                    <button className="sidebar-nav-link" onClick={() => { window.loadStudentClassDocuments && window.loadStudentClassDocuments(); document.getElementById('studentClassDocsArea')?.scrollIntoView({ behavior: 'smooth', block: 'start' }); if (window.innerWidth <= 992) setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-file-pdf fa-fw me-3 text-info"></i> Faculty &amp; Class Files / Notices
                                    </button>
                                    <button className="sidebar-nav-link" data-bs-toggle="modal" data-bs-target="#emailVerificationModal" onClick={() => { window.openEmailVerificationModal?.(); window.innerWidth <= 992 && setIsSidebarOpen(false); }}>
                                        <i className="fa-solid fa-envelope-circle-check fa-fw me-3 text-success"></i> Email Alerts (OTP)
                                    </button>
                                    <div id="studentDownloadTtWrap" className="dropdown">
                                        <button className="btn btn-sm btn-success dropdown-toggle fw-bold d-flex align-items-center justify-content-center gap-2 w-100" type="button" data-bs-toggle="dropdown">
                                            <i className="fa-solid fa-download"></i> Download TT
                                        </button>
                                        <ul className="dropdown-menu dropdown-menu-dark shadow w-100">
                                            <li><a className="dropdown-item" href="#" onClick={(e) => { e.preventDefault(); window.downloadTimetablePNG?.(); if (window.innerWidth <= 992) setIsSidebarOpen(false); }}><i className="fa-solid fa-file-image me-2 text-info"></i> PNG Image</a></li>
                                            <li><a className="dropdown-item" href="#" onClick={(e) => { e.preventDefault(); window.exportTimetableCSV?.(); if (window.innerWidth <= 992) setIsSidebarOpen(false); }}><i className="fa-solid fa-file-csv me-2 text-success"></i> CSV Spreadsheet</a></li>
                                            <li><a className="dropdown-item" href="#" onClick={(e) => { e.preventDefault(); (window.printTimetableOnly ? window.printTimetableOnly() : window.print()); if (window.innerWidth <= 992) setIsSidebarOpen(false); }}><i className="fa-solid fa-file-pdf me-2 text-danger"></i> Print / PDF</a></li>
                                        </ul>
                                    </div>
                                    <button className="sidebar-nav-link text-danger" onClick={() => window.logoutUser?.()}>
                                        <i className="fa-solid fa-right-from-bracket fa-fw me-3"></i> Logout
                                    </button>
                                </>
                            )}
                        </nav>

                        {!isStudent && (
                            <div className="mt-3 pt-2 flex-shrink-0">
                                {isAdmin && (
                                    <div id="adminDownloadTtControl" className="px-2 mb-2">
                                        <div className="p-2 rounded border border-secondary bg-dark">
                                            <div className="d-flex align-items-center justify-content-between gap-2 mb-2">
                                                <span className="small fw-semibold text-white" style={{ fontSize: '0.76rem' }}>
                                                    <i className="fa-solid fa-sliders me-1 text-info"></i> Admin Download TT
                                                </span>
                                                <span id="adminDownloadTtBadge" className="badge bg-success" style={{ fontSize: '0.66rem' }}>Enabled</span>
                                            </div>
                                            <div className="d-flex gap-1">
                                                <button
                                                    type="button"
                                                    id="adminEnableDownloadTtBtn"
                                                    className="btn btn-xs btn-success flex-fill fw-semibold py-1"
                                                    style={{ fontSize: '0.72rem' }}
                                                    onClick={() => window.toggleDownloadTtEnabled?.(true)}
                                                >
                                                    <i className="fa-solid fa-check me-1"></i> Enable
                                                </button>
                                                <button
                                                    type="button"
                                                    id="adminDisableDownloadTtBtn"
                                                    className="btn btn-xs btn-danger flex-fill fw-semibold py-1"
                                                    style={{ fontSize: '0.72rem' }}
                                                    onClick={() => window.toggleDownloadTtEnabled?.(false)}
                                                >
                                                    <i className="fa-solid fa-ban me-1"></i> Disable
                                                </button>
                                            </div>
                                        </div>
                                    </div>
                                )}

                                <div id="sidebarDownloadTtWrap" className="px-2 mb-3 dropdown">
                                    <button className="btn btn-sm btn-success dropdown-toggle fw-bold d-flex align-items-center justify-content-center gap-2 w-100" type="button" data-bs-toggle="dropdown">
                                        <i className="fa-solid fa-download"></i> Download TT
                                    </button>
                                    <ul className="dropdown-menu dropdown-menu-dark shadow w-100">
                                        <li><a className="dropdown-item" href="#" onClick={(e) => { e.preventDefault(); window.downloadTimetablePNG?.(); if (window.innerWidth <= 992) setIsSidebarOpen(false); }}><i className="fa-solid fa-file-image me-2 text-info"></i> PNG Image</a></li>
                                        <li><a className="dropdown-item" href="#" onClick={(e) => { e.preventDefault(); window.exportTimetableCSV?.(); if (window.innerWidth <= 992) setIsSidebarOpen(false); }}><i className="fa-solid fa-file-csv me-2 text-success"></i> CSV Spreadsheet</a></li>
                                        <li><a className="dropdown-item" href="#" onClick={(e) => { e.preventDefault(); (window.printTimetableOnly ? window.printTimetableOnly() : window.print()); if (window.innerWidth <= 992) setIsSidebarOpen(false); }}><i className="fa-solid fa-file-pdf me-2 text-danger"></i> Print / PDF</a></li>
                                    </ul>
                                </div>

                                <div className="mt-2 pt-3 border-top border-secondary">
                                    <button className="sidebar-nav-link text-danger" onClick={() => window.logoutUser?.()}>
                                        <i className="fa-solid fa-right-from-bracket fa-fw me-3"></i> Logout
                                    </button>
                                </div>
                            </div>
                        )}
                    </aside>

                    {/* Mobile Overlay */}
                    <div className={`sidebar-overlay ${isSidebarOpen ? 'open-mobile' : ''}`} onClick={() => setIsSidebarOpen(false)}></div>

                    {/* Main Workspace */}
                    <main className="app-main container-fluid px-4 py-3">
                        {/* Student Dashboard Dynamic Current Period Card */}
                        <div id="studentDynamicDashboard" className="d-none mb-4 row justify-content-start">

                            {/* Current Period Card */}
                            <div className="col-lg-4 col-md-5 col-sm-8 mb-3">
                                <div className="card bg-dark text-white border-secondary shadow-sm h-100" style={{ borderRadius: "10px", overflow: "hidden" }}>
                                    <div className="card-header border-secondary bg-primary bg-gradient py-2">
                                        <h6 className="mb-0 fw-bold small"><i className="fa-solid fa-clock me-2"></i>CURRENT PERIOD</h6>
                                    </div>
                                    <div className="card-body p-3">
                                        <div className="d-flex justify-content-between align-items-center mb-1">
                                            <h6 id="dynCurrentName" className="fw-bold text-info mb-0">Loading...</h6>
                                            <span id="dynCurrentTime" className="badge bg-secondary" style={{ fontSize: "0.7rem" }}>--:--</span>
                                        </div>

                                        <div id="dynCurrentDetails" className="mt-2">
                                            <h5 id="dynCurrentSubject" className="fw-bold mb-2 text-warning">Please wait</h5>
                                            <p className="mb-1 small text-light"><i className="fa-solid fa-user-tie me-2 text-secondary"></i><span id="dynCurrentFaculty"></span></p>
                                            <p className="mb-0 small text-light"><i className="fa-solid fa-location-dot me-2 text-secondary"></i>Room: <span id="dynCurrentRoom"></span></p>
                                        </div>

                                        <div id="dynCurrentStatusMessage" className="d-none mt-2 text-center">
                                            <h5 id="dynStatusText" className="fw-bold mb-0 text-success"></h5>
                                        </div>
                                    </div>
                                    <div className="card-footer border-secondary bg-dark" style={{ fontSize: "0.75rem" }}>
                                        <div className="d-flex justify-content-between align-items-center text-muted">
                                            <span id="dynStudentProfile"><i className="fa-solid fa-graduation-cap me-1"></i>...</span>
                                            <span id="dynNextPeriodBadge" className="badge bg-secondary d-none px-2 py-1">Next: <span id="dynNextPeriodText"></span></span>
                                        </div>
                                    </div>
                                </div>
                            </div>

                        </div>

                        {/* Faculty Next Class Alert */}
                        <div id="facultyNextClassAlert" className="alert alert-primary d-none mb-3 align-items-center shadow-sm" role="alert" style={{ borderLeft: "4px solid #0d6efd" }}>
                            <i className="fa-solid fa-person-chalkboard fa-2x me-3 text-primary"></i>
                            <div>
                                <h6 className="alert-heading mb-1 fw-bold" id="facultyNextClassTitle">Your Next Class</h6>
                                <p className="mb-0 text-dark" id="facultyNextClassText">Loading...</p>
                            </div>
                        </div>

                        {isFaculty && (
                            <div id="facultyAdminTtChangeBanner" className="d-none mb-3"></div>
                        )}





                        <div id="roleBanner" className="alert alert-info py-2 px-3 border-0 rounded-3 d-flex align-items-center justify-content-between mb-3 shadow-sm">
                            <div id="roleBannerTextContainer">
                                <i className="fa-solid fa-shield-halved me-2"></i>
                                <span id="roleBannerText">Logged in as <strong>ADMIN</strong>. Click on any period cell in the grid to edit schedule, swap slots, or assign Placement ALT.</span>
                            </div>
                            <div className="d-flex align-items-center gap-2">
                                <button id="quickAssignBtn" className="btn btn-sm btn-outline-dark py-0 border-0 d-none" onClick={() => window.quickAssignWednesdayALT()}><i className="fa-solid fa-bolt text-warning me-1"></i> Quick Preset: Wed 4,5 ALT</button>
                                <button id="resetTimetableBtn" className="btn btn-sm btn-outline-danger py-0 d-none" onClick={() => window.resetTimetableEdits()}><i className="fa-solid fa-rotate-left me-1"></i> Reset Edits to Default</button>
                                {isAdmin && <button id="adminBannerDownloadTtBtn" type="button" className="btn btn-sm btn-outline-info py-0" onClick={() => window.toggleDownloadTtEnabled?.(!window._downloadTtEnabled)}><i className="fa-solid fa-sliders me-1"></i> Download TT: ON</button>}
                                {!isStudent && <button id="facultyDownloadPngBtn" className="btn btn-sm btn-success py-0" onClick={() => window.downloadTimetablePNG()}><i className="fa-solid fa-download me-1"></i> Download PNG</button>}
                            </div>
                        </div>

                        <div id="notifStatusPanel" className="alert alert-secondary py-2 px-3 border-0 rounded-3 mb-3 shadow-sm small">
                        </div>

                        <div id="adminTTPlaceholder" className="alert alert-warning py-3 px-4 border-0 rounded-3 mb-4 shadow-sm text-center d-none">
                            <i className="fa-solid fa-circle-info me-2 fs-5 mb-2 d-block"></i>
                            <strong>Please select a Department and Section from the dropdowns above to view and edit its timetable.</strong>
                        </div>

                        {isStudent && (
                            <div id="ttPopupOverlayWrapper" className="tt-popup-wrapper">
                                <button id="closeTtPopupBtn" className="btn btn-danger btn-sm d-none" style={{ position: 'fixed', top: '20px', right: '30px', zIndex: 10001, borderRadius: '50%', width: '40px', height: '40px', boxShadow: '0 4px 12px rgba(0,0,0,0.5)' }} onClick={() => window.closeTtPopup?.()}><i className="fa-solid fa-xmark"></i></button>

                                <div className="glass-panel" id="timetableCaptureArea">
                                    <div className="panel-header d-flex flex-wrap justify-content-between align-items-center gap-2">
                                        <h2 className="panel-title d-flex align-items-center gap-2 mb-0">
                                            <i className="fa-solid fa-calendar-days text-info"></i>
                                            <span id="ttTitleHeader" style={{ outline: "none", padding: "2px 5px", borderRadius: "4px", border: "1px dashed transparent" }}>Class Timetable - Academic Schedule</span>
                                            <i id="ttTitleEditIcon" className="fa-solid fa-pencil text-muted d-none" style={{ fontSize: "0.8rem", cursor: "pointer" }} title="Edit Title"></i>
                                        </h2>
                                        <div className="d-flex flex-wrap align-items-center gap-2">
                                            <div className="d-flex align-items-center gap-1 bg-dark bg-opacity-50 px-2 py-1 rounded border border-secondary">
                                                <label htmlFor="ttEffectiveDatePicker" className="small text-muted mb-0 me-1">Date:</label>
                                                <input type="date" id="ttEffectiveDatePicker" className="form-control form-control-sm bg-dark text-white border-secondary" style={{ width: "140px", fontSize: "0.78rem" }} onChange={() => window.onEffectiveDateChange?.()} />
                                                <button type="button" className="btn btn-xs btn-outline-info py-0 px-2" style={{ fontSize: "0.72rem" }} onClick={() => window.resetEffectiveDateToToday?.()}>Today</button>
                                            </div>
                                            <span id="ttEffectiveDateBadge" className="badge bg-info text-dark d-none"></span>
                                            {isStudent && (
                                                <button className="btn btn-sm btn-outline-danger ms-1" onClick={() => document.getElementById('ttPopupOverlayWrapper')?.classList.add('d-none')} title="Close Timetable">
                                                    <i className="fa-solid fa-xmark"></i>
                                                </button>
                                            )}
                                        </div>
                                    </div>
                                                    <div className="p-3 tt-table-wrapper">
                                                        <table className={`tt-table ${isStudent ? 'student-view-tt' : ''}`}>
                                                            <thead>
                                                                <tr>
                                                                    <th style={{ width: "100px" }}>Day Order</th>
                                                                    <th>1<br /><small className="text-dim" id="ttHeaderP1">08.40 - 09.40</small></th>
                                                                    <th>2<br /><small className="text-dim" id="ttHeaderP2">09.40 - 10.40</small></th>
                                                                    <th className="text-warning text-center" style={{ width: "35px", lineHeight: "1.2", padding: "0.25rem" }} id="ttHeaderTea">10.40<br />-<br />11.00</th>
                                                                    <th>3<br /><small className="text-dim" id="ttHeaderP3">11.00 - 12.00</small></th>
                                                                    <th>4<br /><small className="text-dim" id="ttHeaderP4">12.00 - 01.00</small></th>
                                                                    <th className="text-warning text-center" style={{ width: "35px", lineHeight: "1.2", padding: "0.25rem" }} id="ttHeaderLunch">01.00<br />-<br />01.40</th>
                                                                    <th>5<br /><small className="text-dim" id="ttHeaderP5">01.40 - 02.30</small></th>
                                                                    <th>ACT<br /><small className="text-dim" id="ttHeaderAct">Activity</small></th>
                                                                    <th>6<br /><small className="text-dim" id="ttHeaderP6">02.30 - 03.20</small></th>
                                                                    <th>7<br /><small className="text-dim" id="ttHeaderP7">03.20 - 04.10</small></th>
                                                                </tr>
                                                            </thead>
                                                            <tbody id="ttGridBody">

                                                            </tbody>
                                                        </table>
                                                    </div>
                                                </div>

                                                <div className="glass-panel mt-3" id="studentFacultyAvailabilityArea">
                                                    <div className="panel-header">
                                                        <h3 className="panel-title"><i className="fa-solid fa-people-arrows text-warning"></i> Faculty Availability (Today)</h3>
                                                    </div>
                                                    <div className="table-responsive p-2">
                                                        <table className="ref-table">
                                                            <thead>
                                                                <tr>
                                                                    <th>Staff Name</th>
                                                                    <th>Department</th>
                                                                    <th>Status (Today)</th>
                                                                </tr>
                                                            </thead>
                                                            <tbody id="studentFacultyAvailabilityBody">
                                                            </tbody>
                                                        </table>
                                                    </div>
                                                </div>

                                                <div className="glass-panel mt-3" id="studentClassDocsArea">
                                                    <div className="panel-header d-flex justify-content-between align-items-center">
                                                        <h3 className="panel-title"><i className="fa-solid fa-file-pdf text-info me-2"></i> Faculty &amp; Class Advisor Notices &amp; Files (Class Only)</h3>
                                                        <button type="button" className="btn btn-sm btn-outline-info py-0 px-2" onClick={() => window.loadStudentClassDocuments?.()}>
                                                            <i className="fa-solid fa-rotate me-1"></i> Refresh
                                                        </button>
                                                    </div>
                                                    <div className="p-3" id="studentClassDocsBody">
                                                        <div className="small text-muted">Loading class documents...</div>
                                                    </div>
                                                </div>
                                            </div>
                        )}
                                            {isFaculty && (
                                                <div className="glass-panel mt-3" id="facultyPersonalTTArea">
                                                    <div className="panel-header d-flex align-items-center justify-content-between">
                                                        <h3 className="panel-title">
                                                            <i className="fa-solid fa-calendar-user text-info me-2"></i>
                                                            My Personal Timetable
                                                        </h3>
                                                        <button
                                                            className="btn btn-sm btn-outline-info d-flex align-items-center gap-1"
                                                            data-bs-toggle="modal"
                                                            data-bs-target="#myTimetableModal"
                                                            onClick={() => { window.renderMyTimetable && window.renderMyTimetable(); }}
                                                        >
                                                            <i className="fa-solid fa-pen-to-square"></i> Edit
                                                        </button>
                                                    </div>
                                                    <div className="p-2" id="facultyPersonalTTPanel">
                                                        <div className="text-center py-4 text-muted">
                                                            <i className="fa-solid fa-spinner fa-spin fs-3 mb-2 d-block"></i>
                                                            <small>Loading your timetable...</small>
                                                        </div>
                                                    </div>
                                                </div>
                                            )}


                                            {isAdmin && (
                                                <div className="mt-4 px-2" id="adminControlPanelContainer">
                                                    <h4 className="text-info fw-bold mb-4"><i className="fa-solid fa-shield-halved me-2"></i> {isAdmin ? 'Admin Control Panel' : 'Faculty Control Panel'}</h4>
                                                    <div className="row g-4">
                                                        {isAdmin && (
                                                            <div className="col-lg-4 col-md-6 col-sm-12">
                                                                <div className="card bg-dark border-secondary h-100 shadow" style={{ cursor: "pointer", transition: "transform 0.2s, box-shadow 0.2s", minHeight: "140px" }} data-bs-toggle="modal" data-bs-target="#adminFacultyDetailsModal" onClick={() => window.renderAdminFacultyDetails && window.renderAdminFacultyDetails()} onMouseOver={(e) => { e.currentTarget.style.transform = 'translateY(-5px)'; e.currentTarget.style.boxShadow = '0 8px 24px rgba(255,193,7,0.15)'; }} onMouseOut={(e) => { e.currentTarget.style.transform = 'translateY(0)'; e.currentTarget.style.boxShadow = ''; }}>
                                                                    <div className="card-body p-4 text-center d-flex flex-column align-items-center justify-content-center">
                                                                        <i className="fa-solid fa-address-card text-warning mb-3" style={{ fontSize: "2.5rem" }}></i>
                                                                        <h5 className="text-light fw-bold mb-2">Faculty Details</h5>
                                                                        <p className="text-muted small mb-0">View complete details of enrolled faculty members.</p>
                                                                    </div>
                                                                </div>
                                                            </div>
                                                        )}
                                                        {isAdmin && (
                                                            <div className="col-lg-4 col-md-6 col-sm-12">
                                                                <div className="card bg-dark border-secondary h-100 shadow" style={{ cursor: "pointer", transition: "transform 0.2s, box-shadow 0.2s", minHeight: "140px" }} data-bs-toggle="modal" data-bs-target="#manageSectionsModal" onClick={() => { window.renderSectionsList && window.renderSectionsList(); }} onMouseOver={(e) => { e.currentTarget.style.transform = 'translateY(-5px)'; e.currentTarget.style.boxShadow = '0 8px 24px rgba(40,167,69,0.15)'; }} onMouseOut={(e) => { e.currentTarget.style.transform = 'translateY(0)'; e.currentTarget.style.boxShadow = ''; }}>
                                                                    <div className="card-body p-4 text-center d-flex flex-column align-items-center justify-content-center">
                                                                        <i className="fa-solid fa-school text-success mb-3" style={{ fontSize: "2.5rem" }}></i>
                                                                        <h5 className="text-light fw-bold mb-2">Manage Classes</h5>
                                                                        <p className="text-muted small mb-0">Create and manage departments, years, and sections.</p>
                                                                    </div>
                                                                </div>
                                                            </div>
                                                        )}
                                                        {isAdmin && (
                                                            <div className="col-lg-4 col-md-6 col-sm-12">
                                                                <div className="card bg-dark border-secondary h-100 shadow" style={{ cursor: "pointer", transition: "transform 0.2s, box-shadow 0.2s", minHeight: "140px" }} data-bs-toggle="modal" data-bs-target="#manageFacultyModal" onMouseOver={(e) => { e.currentTarget.style.transform = 'translateY(-5px)'; e.currentTarget.style.boxShadow = '0 8px 24px rgba(220,53,69,0.15)'; }} onMouseOut={(e) => { e.currentTarget.style.transform = 'translateY(0)'; e.currentTarget.style.boxShadow = ''; }}>
                                                                    <div className="card-body p-4 text-center d-flex flex-column align-items-center justify-content-center">
                                                                        <i className="fa-solid fa-chalkboard-user text-danger mb-3" style={{ fontSize: "2.5rem" }}></i>
                                                                        <h5 className="text-light fw-bold mb-2">Manage Faculty</h5>
                                                                        <p className="text-muted small mb-0">Register and manage faculty members.</p>
                                                                    </div>
                                                                </div>
                                                            </div>
                                                        )}
                                                        {isAdmin && (
                                                            <div className="col-lg-4 col-md-6 col-sm-12">
                                                                <div className="card bg-dark border-secondary h-100 shadow" style={{ cursor: "pointer", transition: "transform 0.2s, box-shadow 0.2s", minHeight: "140px" }} data-bs-toggle="modal" data-bs-target="#adminResourcesModal" onMouseOver={(e) => { e.currentTarget.style.transform = 'translateY(-5px)'; e.currentTarget.style.boxShadow = '0 8px 24px rgba(0,188,255,0.15)'; }} onMouseOut={(e) => { e.currentTarget.style.transform = 'translateY(0)'; e.currentTarget.style.boxShadow = ''; }}>
                                                                    <div className="card-body p-4 text-center d-flex flex-column align-items-center justify-content-center">
                                                                        <i className="fa-solid fa-database text-info mb-3" style={{ fontSize: "2.5rem" }}></i>
                                                                        <h5 className="text-light fw-bold mb-2">Manage Subjects</h5>
                                                                        <p className="text-muted small mb-0">Add, edit, or remove subjects and timetable defaults.</p>
                                                                    </div>
                                                                </div>
                                                            </div>
                                                        )}
                                                        {isAdmin && (
                                                            <div className="col-lg-4 col-md-6 col-sm-12">
                                                                <div className="card bg-dark border-secondary h-100 shadow" style={{ cursor: "pointer", transition: "transform 0.2s, box-shadow 0.2s", minHeight: "140px" }} data-bs-toggle="modal" data-bs-target="#adminVenuesModal" onMouseOver={(e) => { e.currentTarget.style.transform = 'translateY(-5px)'; e.currentTarget.style.boxShadow = '0 8px 24px rgba(25,200,100,0.15)'; }} onMouseOut={(e) => { e.currentTarget.style.transform = 'translateY(0)'; e.currentTarget.style.boxShadow = ''; }}>
                                                                    <div className="card-body p-4 text-center d-flex flex-column align-items-center justify-content-center">
                                                                        <i className="fa-solid fa-map-location-dot text-success mb-3" style={{ fontSize: "2.5rem" }}></i>
                                                                        <h5 className="text-light fw-bold mb-2">Manage Venues</h5>
                                                                        <p className="text-muted small mb-0">Configure classrooms, laboratories, and lecture halls.</p>
                                                                    </div>
                                                                </div>
                                                            </div>
                                                        )}
                                                        <div className="col-lg-4 col-md-6 col-sm-12">
                                                            <div className="card bg-dark border-secondary h-100 shadow" style={{ cursor: "pointer", transition: "transform 0.2s, box-shadow 0.2s", minHeight: "140px" }} data-bs-toggle="modal" data-bs-target="#manageRosterModal" onMouseOver={(e) => { e.currentTarget.style.transform = 'translateY(-5px)'; e.currentTarget.style.boxShadow = '0 8px 24px rgba(130,100,255,0.15)'; }} onMouseOut={(e) => { e.currentTarget.style.transform = 'translateY(0)'; e.currentTarget.style.boxShadow = ''; }}>
                                                                <div className="card-body p-4 text-center d-flex flex-column align-items-center justify-content-center">
                                                                    <i className="fa-solid fa-users-gear mb-3" style={{ fontSize: "2.5rem", color: "var(--sece-indigo, #7c6fe0)" }}></i>
                                                                    <h5 className="text-light fw-bold mb-2">Sections &amp; Students</h5>
                                                                    <p className="text-muted small mb-0">Manage section rosters and student data.</p>
                                                                </div>
                                                            </div>
                                                        </div>
                                                        <div className="col-lg-4 col-md-6 col-sm-12">
                                                            <div className="card bg-dark border-secondary h-100 shadow" style={{ cursor: "pointer", transition: "transform 0.2s, box-shadow 0.2s", minHeight: "140px" }} data-bs-toggle="modal" data-bs-target="#adminViewEditTimetableModal" onClick={() => window.initAdminViewEditTimetableModal && window.initAdminViewEditTimetableModal()} onMouseOver={(e) => { e.currentTarget.style.transform = 'translateY(-5px)'; e.currentTarget.style.boxShadow = '0 8px 24px rgba(255,100,200,0.15)'; }} onMouseOut={(e) => { e.currentTarget.style.transform = 'translateY(0)'; e.currentTarget.style.boxShadow = ''; }}>
                                                                <div className="card-body p-4 text-center d-flex flex-column align-items-center justify-content-center">
                                                                    <i className="fa-solid fa-table-list text-pink mb-3" style={{ fontSize: "2.5rem", color: "var(--bs-pink, #d63384)" }}></i>
                                                                    <h5 className="text-light fw-bold mb-2">View / Edit Timetable</h5>
                                                                    <p className="text-muted small mb-0">Select batch, dept, year, and section to edit timetable.</p>
                                                                </div>
                                                            </div>
                                                        </div>

                                                        <div className="col-lg-4 col-md-6 col-sm-12">
                                                            <div className="card bg-dark border-secondary h-100 shadow" style={{ cursor: "pointer", transition: "transform 0.2s, box-shadow 0.2s", minHeight: "140px" }} data-bs-toggle="modal" data-bs-target="#viewSectionsModal" onClick={() => window.renderSectionsList && window.renderSectionsList()} onMouseOver={(e) => { e.currentTarget.style.transform = 'translateY(-5px)'; e.currentTarget.style.boxShadow = '0 8px 24px rgba(230,100,50,0.2)'; }} onMouseOut={(e) => { e.currentTarget.style.transform = 'translateY(0)'; e.currentTarget.style.boxShadow = ''; }}>
                                                                <div className="card-body p-4 text-center d-flex flex-column align-items-center justify-content-center">
                                                                    <i className="fa-solid fa-folder-tree text-danger mb-3" style={{ fontSize: "2.5rem" }}></i>
                                                                    <h5 className="text-light fw-bold mb-2">View Sections</h5>
                                                                    <p className="text-muted small mb-0">View and manage all academic sections created.</p>
                                                                </div>
                                                            </div>
                                                        </div>
                                                        <div className="col-lg-4 col-md-6 col-sm-12">
                                                            <div id="adminCoverageHistoryCard" className="card bg-dark border-secondary h-100 shadow" style={{ cursor: "pointer", transition: "transform 0.2s, box-shadow 0.2s", minHeight: "140px" }} onClick={() => window.openCoverageHistoryModal && window.openCoverageHistoryModal()} onMouseOver={(e) => { e.currentTarget.style.transform = 'translateY(-5px)'; e.currentTarget.style.boxShadow = '0 8px 24px rgba(255,193,7,0.2)'; }} onMouseOut={(e) => { e.currentTarget.style.transform = 'translateY(0)'; e.currentTarget.style.boxShadow = ''; }}>
                                                                <div className="card-body p-4 text-center d-flex flex-column align-items-center justify-content-center">
                                                                    <i className="fa-solid fa-clock-rotate-left text-warning mb-3" style={{ fontSize: "2.5rem" }}></i>
                                                                    <h5 className="text-light fw-bold mb-2">Coverage History</h5>
                                                                    <p className="text-muted small mb-0">Total periods covered per faculty and substitution history.</p>
                                                                </div>
                                                            </div>
                                                        </div>
                                                        {isAdmin && (
                                                            <div className="col-lg-4 col-md-6 col-sm-12">
                                                                <div id="adminAcademicCalendarCard" className="card bg-dark border-secondary h-100 shadow" style={{ cursor: "pointer", transition: "transform 0.2s, box-shadow 0.2s", minHeight: "140px" }} onClick={() => window.openAcademicCalendarModal && window.openAcademicCalendarModal()} onMouseOver={(e) => { e.currentTarget.style.transform = 'translateY(-5px)'; e.currentTarget.style.boxShadow = '0 8px 24px rgba(13,202,240,0.2)'; }} onMouseOut={(e) => { e.currentTarget.style.transform = 'translateY(0)'; e.currentTarget.style.boxShadow = ''; }}>
                                                                    <div className="card-body p-4 text-center d-flex flex-column align-items-center justify-content-center">
                                                                        <i className="fa-solid fa-calendar-days text-info mb-3" style={{ fontSize: "2.5rem" }}></i>
                                                                        <h5 className="text-light fw-bold mb-2">Academic Calendar</h5>
                                                                        <p className="text-muted small mb-0">Upload semester calendar (PDF/Image) &amp; holidays for faculty &amp; students.</p>
                                                                    </div>
                                                                </div>
                                                            </div>
                                                        )}
                                                        {isAdmin && (
                                                            <div className="col-lg-4 col-md-6 col-sm-12">
                                                                <div className="card bg-dark border-secondary h-100 shadow" style={{ cursor: "pointer", transition: "transform 0.2s, box-shadow 0.2s", minHeight: "140px" }} data-bs-toggle="modal" data-bs-target="#viewCredentialsModal" onClick={() => window.renderCredentialsList && window.renderCredentialsList()} onMouseOver={(e) => { e.currentTarget.style.transform = 'translateY(-5px)'; e.currentTarget.style.boxShadow = '0 8px 24px rgba(0,255,150,0.2)'; }} onMouseOut={(e) => { e.currentTarget.style.transform = 'translateY(0)'; e.currentTarget.style.boxShadow = ''; }}>
                                                                    <div className="card-body p-4 text-center d-flex flex-column align-items-center justify-content-center">
                                                                        <i className="fa-solid fa-key text-success mb-3" style={{ fontSize: "2.5rem" }}></i>
                                                                        <h5 className="text-light fw-bold mb-2">View Usernames / Passwords</h5>
                                                                        <p className="text-muted small mb-0">View all Enrolled Student and Faculty Credentials.</p>
                                                                    </div>
                                                                </div>
                                                            </div>
                                                        )}
                                                    </div>
                                                </div>
                                            )}

                                        </main>
                                    </div>
                                </div>



                                {/* ===== User Credentials Modal (Admin Only) ===== */}
                                <div className="modal fade" id="viewCredentialsModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-success fw-bold">
                                                    <i className="fa-solid fa-key me-2"></i> User Credentials
                                                </h5>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body">
                                                {/* Search bar */}
                                                <div className="input-group mb-3">
                                                    <span className="input-group-text bg-dark text-muted border-secondary">
                                                        <i className="fa-solid fa-magnifying-glass"></i>
                                                    </span>
                                                    <input id="credSearchInput" type="text" className="form-control bg-dark text-white border-secondary"
                                                        placeholder="Search by username, name or section..."
                                                        onInput={() => window.filterCredentials && window.filterCredentials()} />
                                                    <button className="btn btn-primary" onClick={() => window.filterCredentials && window.filterCredentials()}>Search</button>
                                                </div>
                                                {/* Role Tabs */}
                                                <ul className="nav nav-tabs border-secondary mb-3" id="credTabs">
                                                    <li className="nav-item">
                                                        <button className="nav-link active text-white" id="credTabStudents" onClick={() => window.switchCredTab && window.switchCredTab('STUDENT')}>Students</button>
                                                    </li>
                                                    <li className="nav-item">
                                                        <button className="nav-link text-info" id="credTabFaculty" onClick={() => window.switchCredTab && window.switchCredTab('FACULTY')}>Faculty</button>
                                                    </li>
                                                </ul>
                                                {/* Table */}
                                                <div className="table-responsive">
                                                    <table className="table table-dark table-striped table-hover align-middle small">
                                                        <thead>
                                                            <tr>
                                                                <th>#</th>
                                                                <th>Register No / Username</th>
                                                                <th>Name</th>
                                                                <th>Section / Dept</th>
                                                                <th>Password</th>
                                                                <th>Status</th>
                                                                <th>Action</th>
                                                            </tr>
                                                        </thead>
                                                        <tbody id="credentialsTableBody">
                                                            <tr><td colSpan="7" className="text-center text-muted">Loading...</td></tr>
                                                        </tbody>
                                                    </table>
                                                </div>
                                                <p className="small text-muted mt-2 mb-0">
                                                    <i className="fa-solid fa-lock me-1"></i>
                                                    This section is visible to Admin only. Passwords shown are the plain-text credentials used during registration.
                                                </p>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                {/* Admin Reset Password Modal */}
                                <div className="modal fade" id="adminResetPasswordModal" tabIndex="-1">
                                    <div className="modal-dialog modal-dialog-centered modal-sm">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h6 className="modal-title text-warning fw-bold"><i className="fa-solid fa-key me-2"></i>Reset Password</h6>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body">
                                                <p className="small text-muted mb-2">Reset password for: <strong className="text-info" id="resetPasswordUsername"></strong></p>
                                                <input type="hidden" id="resetPasswordUsernameInput" />
                                                <input type="text" id="adminNewPassword" className="form-control form-control-sm bg-dark text-white border-secondary mb-3" placeholder="Enter new password" />
                                                <button type="button" className="btn btn-warning btn-sm w-100" onClick={() => window.adminSubmitResetPassword && window.adminSubmitResetPassword()}>
                                                    <i className="fa-solid fa-check me-2"></i>Reset Now
                                                </button>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="editPeriodModal" tabIndex="-1">
                                    <div className="modal-dialog modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title fw-bold text-info"><i className="fa-solid fa-pen-to-square me-2"></i> Edit Period Schedule</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <form id="editPeriodForm">
                                                    <input type="hidden" id="editDay" />
                                                    <input type="hidden" id="editPeriod" />

                                                    <div className="mb-3">
                                                        <label className="form-label small text-muted">Selected Slot</label>
                                                        <input type="text" id="editSlotLabel" className="form-readonly form-control form-control-sm bg-secondary  border-0" readOnly />
                                                    </div>

                                                    <div className="mb-3">
                                                        <label className="form-label small text-muted">Subject / Course Code</label>
                                                        <input type="text" id="editSubjectSelect" className="form-control form-control-sm bg-dark text-white border-secondary" list="subjectOptions" onChange={() => window.onSubjectSelectChange()} placeholder="Select or type new subject" />
                                                        <datalist id="subjectOptions">
                                                            <option value="ALT">ALT - U23EM753 Advanced Logical Thinking (Placement Team)</option>
                                                            <option value="SE">SE - U23IT481 Software Engineering</option>
                                                            <option value="JAVA">JAVA - U23CS491 Java Programming</option>
                                                            <option value="AIML">AIML - U23AM495 Artificial Intelligence & ML</option>
                                                            <option value="DM">DM - U23MA204 Discrete Mathematics</option>
                                                            <option value="DAA">DAA - U23CS403 Design & Analysis of Algorithms</option>
                                                            <option value="DBMS">DBMS - U23CS404 Database Management Systems</option>
                                                            <option value="JAVA LAB">JAVA LAB - Full Stack Lab</option>
                                                            <option value="SE LAB">SE LAB - Intel AI Lab</option>
                                                            <option value="DAA LAB">DAA LAB - Full Stack Lab</option>
                                                            <option value="DBMS LAB">DBMS LAB - Cloud & DevOps Lab</option>
                                                            <option value="COE">COE - Center of Excellence</option>
                                                            <option value="UHV">UHV - Universal Human Values</option>
                                                            <option value="SS">SS - Soft Skills</option>
                                                            <option value="LIB">LIB - Library</option>
                                                            <option value="TWM">TWM - Total Wellness Management</option>
                                                            <option value="AIML Project">AIML Project - Project Lab</option>
                                                            <option value="JAVA PROJECT">JAVA PROJECT - Full Stack Lab</option>
                                                        </datalist>
                                                    </div>

                                                    <div className="row g-2 mb-3">
                                                        <div className="col-md-6">
                                                            <label className="form-label small text-muted">Faculty Incharge</label>
                                                            <input type="text" id="editFaculty" list="savedStaffOptions" className="form-control form-control-sm bg-dark text-white border-secondary" defaultValue="Dr.S.K.Harikarthick, ASP/CSE" onInput={() => window.checkEditPeriodFacultyConflict && window.checkEditPeriodFacultyConflict()} onChange={() => window.checkEditPeriodFacultyConflict && window.checkEditPeriodFacultyConflict()} />
                                                            <datalist id="savedStaffOptions"></datalist>
                                                        </div>
                                                        <div className="col-md-6">
                                                            <label className="form-label small text-muted">Venue / Classroom / Lab</label>
                                                            <input type="text" id="editVenue" list="savedVenueOptions" className="form-control form-control-sm bg-dark text-white border-secondary" defaultValue="SF 04" />
                                                        </div>
                                                    </div>
                                                    <div id="editPeriodConflictAlert" className="alert alert-warning py-2 px-3 small d-none mb-3" role="alert"></div>

                                                    <div className="row g-2 mb-3">
                                                        <div className="col-md-6">
                                                            <label className="form-label small text-muted">Category</label>
                                                            <select id="editCategory" className="form-select form-select-sm bg-dark text-white border-secondary">
                                                                <option value="cat-theory">Theory Course</option>
                                                                <option value="cat-lab">Practical / Lab</option>
                                                                <option value="cat-alt">Professional / Placement (ALT)</option>
                                                                <option value="cat-project">Project / COE</option>
                                                            </select>
                                                        </div>
                                                        <div className="col-md-6 d-flex align-items-end">
                                                            <button type="button" className="btn btn-sm btn-outline-warning w-100" onClick={() => window.setAsWednesdayALT()} >
                                                                <i className="fa-solid fa-star me-1"></i> Set Placement ALT
                                                            </button>
                                                        </div>
                                                    </div>

                                                    <div className="mb-3">
                                                        <label className="form-label small text-muted">Change Type</label>
                                                        <div className="form-check">
                                                            <input className="form-check-input bg-dark border-secondary" type="radio" name="editPeriodType" id="editTypeTemporary" value="temporary" defaultChecked />
                                                            <label className="form-check-label small text-info" htmlFor="editTypeTemporary">Only for today (Temporary substitution)</label>
                                                        </div>
                                                        <div className="form-check">
                                                            <input className="form-check-input bg-dark border-secondary" type="radio" name="editPeriodType" id="editTypePermanent" value="permanent" />
                                                            <label className="form-check-label small text-warning" htmlFor="editTypePermanent">Make permanent (Change base timetable)</label>
                                                        </div>
                                                    </div>

                                                    <div className="alert alert-warning py-2 small mb-0">
                                                        <i className="fa-solid fa-triangle-exclamation me-1"></i> Saving changes will automatically send SMS & Email notifications to all enrolled students in this section.
                                                    </div>
                                                </form>
                                            </div>
                                            <div className="modal-footer border-secondary">
                                                <button type="button" className="btn btn-sm btn-secondary" data-bs-dismiss="modal">Cancel</button>
                                                <button type="button" className="btn btn-sm btn-primary" onClick={() => window.savePeriodChanges()} ><i className="fa-solid fa-check me-1"></i> Save Period Changes</button>
                                            </div>
                                        </div>
                                    </div>
                                </div>


                                {!isAdmin && (
                                    <div className="modal fade" id="notificationModal" tabIndex="-1">
                                        <div className="modal-dialog modal-dialog-centered">
                                            <div className="modal-content bg-dark text-white border-secondary">
                                                <div className="modal-header border-secondary">
                                                    <h5 className="modal-title text-warning fw-bold"><i className="fa-solid fa-bell me-2"></i> Register Phone & Email Notifications</h5>
                                                    <div>
                                                        <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                    </div>
                                                </div>
                                                <div className="modal-body">
                                                    <p className="small text-muted">Students and Faculty can register their email address and mobile phone number to receive instant SMS & Email schedule reminders, period changes, and attendance alerts.</p>

                                                    <form id="notifRegisterForm" onSubmit={(event) => window.handleNotificationRegister(event)} >
                                                        <div className="mb-3">
                                                            <label className="form-label small text-white">Full Name</label>
                                                            <input type="text" id="notifName" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. Mithil Pranav" required />
                                                        </div>

                                                        <div className="row g-2 mb-3">
                                                            <div className="col-md-6">
                                                                <label id="studentEmailLabel" className="form-label small text-white"><i className="fa-solid fa-envelope text-info me-1"></i> Student Email ID</label>
                                                                <input type="email" id="notifEmail" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="student@sece.ac.in" required />
                                                            </div>
                                                            <div className="col-md-6">
                                                                <label className="form-label small text-white"><i className="fa-solid fa-mobile-screen-button text-success me-1"></i> Mobile Phone (SMS)</label>
                                                                <input type="tel" id="notifPhone" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="+91 9876543210" required />
                                                            </div>
                                                        </div>

                                                        <div className="mb-3">
                                                            <label className="form-label small text-white">Select Notification Preferences</label>
                                                            <div className="form-check">
                                                                <input className="form-check-input" type="checkbox" id="prefClassAlert" defaultChecked />
                                                                <label className="form-check-label small" htmlFor="prefClassAlert">15 Minutes Before Class Reminder</label>
                                                            </div>
                                                            <div className="form-check" id="prefTimetableContainer">
                                                                <input className="form-check-input" type="checkbox" id="prefChangeAlert" defaultChecked />
                                                                <label className="form-check-label small" htmlFor="prefChangeAlert">Timetable / Period Substitution SMS Alert</label>
                                                            </div>
                                                            <div className="form-check" id="prefWedContainer">
                                                                <input className="form-check-input" type="checkbox" id="prefWednesdayALT" defaultChecked />
                                                                <label className="form-check-label small" htmlFor="prefWednesdayALT">Wednesday Placement ALT Class Reminder</label>
                                                            </div>
                                                        </div>

                                                        <button type="submit" className="btn btn-sm btn-info w-100 font-semibold"><i className="fa-solid fa-paper-plane me-1"></i> Register & Send Test Notification</button>
                                                    </form>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                )}


                                <div className="modal fade" id="forgotPasswordModal" tabIndex="-1">
                                    <div className="modal-dialog modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-warning fw-bold"><i className="fa-solid fa-key me-2"></i> Forgot Password? Reset It Here</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <p className="small text-muted mb-3">Admin can reset the fixed Admin account password. Students/Faculty must verify their registered mobile number before resetting.</p>
                                                <form id="forgotPasswordForm" onSubmit={(event) => window.handleForgotPasswordSubmit(event)} >
                                                    <div className="mb-3">
                                                        <label className="form-label small text-white fw-semibold">Account Type</label>
                                                        <select id="fpUserType" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.updateForgotPasswordHint()} >
                                                            <option value="STUDENT">Student</option>
                                                            <option value="FACULTY">Faculty Member</option>
                                                            <option value="CLASS_ADVISOR">Class Advisor</option>
                                                            <option value="ADMIN">Administrator</option>
                                                        </select>
                                                    </div>
                                                    <div className="mb-3">
                                                        <label className="form-label small text-white fw-semibold">Username</label>
                                                        <input type="text" id="fpIdentifier" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. sarjuk23" pattern="[a-z0-9]+"
                                                            onInput={(e) => { e.target.value = e.target.value.toLowerCase().replace(/[^a-z0-9]/g, ''); window.invalidateRecoveryVerification?.(); }} required />
                                                        <div id="fpUsernameHint" className="form-text text-muted">Student username = "s" + first 4 letters of first name + last name initial + a number. Example: sarjuk23. Lowercase only.</div>
                                                    </div>
                                                    <div className="mb-3" id="fpMobileGroup">
                                                        <label className="form-label small text-white fw-semibold"><i className="fa-solid fa-mobile-screen-button text-success me-1"></i> Registered Mobile Number</label>
                                                        <input type="tel" id="fpMobile" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="9876543210" autoComplete="tel"
                                                            onInput={() => window.invalidateRecoveryVerification?.()} required />
                                                        <div id="fpMobileHint" className="form-text text-muted">Required for Student/Faculty recovery. Admin recovery does not use a mobile number.</div>
                                                    </div>
                                                    <div className="mb-3 d-none" id="fpAdminEmailGroup">
                                                        <label className="form-label small text-white fw-semibold">Administrator Email</label>
                                                        <input type="email" id="fpAdminEmail" className="form-control form-control-sm bg-dark text-white border-secondary" autoComplete="email"
                                                            onInput={() => window.invalidateRecoveryVerification?.()} />
                                                    </div>
                                                    <button type="button" id="fpVerifyButton" className="btn btn-sm btn-outline-info w-100 mb-3"
                                                        onClick={() => window.verifyRecoveryMobile?.()}>
                                                        Verify mobile number
                                                    </button>
                                                    <div id="fpRecoveryStatus" className="small mb-3" role="status" aria-live="polite"></div>
                                                    <div className="mb-3">
                                                        <label className="form-label small text-white fw-semibold">Enter New Password</label>
                                                        <div className="input-group input-group-sm">
                                                            <input type="password" id="fpNewPassword" className="form-control bg-dark text-white border-secondary" placeholder="Enter new password" pattern="[a-z0-9]+"
                                                                onInput={(e) => e.target.value = e.target.value.toLowerCase().replace(/[^a-z0-9]/g, '')} required minLength="4" disabled />
                                                            <button type="button" className="btn btn-outline-secondary" aria-label="Show new password" aria-pressed="false"
                                                                onClick={(event) => window.togglePasswordVisibility?.('fpNewPassword', event.currentTarget)}><i className="fa-solid fa-eye"></i></button>
                                                        </div>
                                                    </div>
                                                    <div className="mb-3">
                                                        <label className="form-label small text-white fw-semibold">Re-enter New Password</label>
                                                        <div className="input-group input-group-sm">
                                                            <input type="password" id="fpConfirmPassword" className="form-control bg-dark text-white border-secondary" placeholder="Re-enter new password" pattern="[a-z0-9]+"
                                                                onInput={(e) => e.target.value = e.target.value.toLowerCase().replace(/[^a-z0-9]/g, '')} required minLength="4" disabled />
                                                            <button type="button" className="btn btn-outline-secondary" aria-label="Show confirmation password" aria-pressed="false"
                                                                onClick={(event) => window.togglePasswordVisibility?.('fpConfirmPassword', event.currentTarget)}><i className="fa-solid fa-eye"></i></button>
                                                        </div>
                                                    </div>
                                                    <button type="submit" id="fpSubmitButton" className="btn btn-sm btn-warning w-100 fw-bold" disabled><i className="fa-solid fa-rotate me-1"></i> Submit</button>
                                                </form>
                                            </div>
                                        </div>
                                    </div>
                                </div>




                                <div className="modal fade" id="manageRosterModal" tabIndex="-1">
                                    <div className="modal-dialog modal-lg modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-info fw-bold"><i className="fa-solid fa-users-gear me-2"></i> <span id="manageRosterModalTitle">Manage Students Roster</span></h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <p id="sectionsAdminOnlyNote" className="small text-muted d-none mb-2"><i className="fa-solid fa-lock me-1"></i> Section management is restricted to Admin accounts.</p>

                                                <div>
                                                    <div className="row g-2 mb-3 align-items-end">
                                                        <div className="col-md-12 d-flex gap-2 justify-content-end align-items-end">
                                                            <div className="input-group input-group-sm" style={{ maxWidth: '200px' }}>
                                                                <input type="text" id="rosterSearchRegNo" className="form-control bg-dark text-white border-secondary" placeholder="Reg No..." />
                                                                <button type="button" className="btn btn-outline-info" onClick={() => window.searchStudentInRoster()} title="Search Details"><i className="fa-solid fa-search"></i></button>
                                                            </div>
                                                            {!isAdmin && (
                                                                <button id="addStudentBtn" className="btn btn-sm btn-success" style={{ whiteSpace: 'nowrap' }} onClick={() => window.toggleAddStudentForm()} ><i className="fa-solid fa-user-plus me-1"></i> Add Student</button>
                                                            )}
                                                            <button type="button" className="btn btn-sm btn-outline-info" onClick={() => window.downloadStudentExcel && window.downloadStudentExcel()} style={{ whiteSpace: 'nowrap' }}>
                                                                <i className="fa-solid fa-file-arrow-down me-1"></i> Download Excel
                                                            </button>
                                                            <input type="file" id="importStudentExcelInput" accept=".xlsx, .xls, .csv" style={{ display: "none" }} onChange={(e) => window.importStudentExcel && window.importStudentExcel(e)} />
                                                            <button type="button" className="btn btn-sm btn-outline-success" onClick={() => document.getElementById('importStudentExcelInput').click()} style={{ whiteSpace: 'nowrap' }}>
                                                                <i className="fa-solid fa-file-excel me-1"></i> Import Excel
                                                            </button>
                                                        </div>
                                                    </div>
                                                    <div className="d-flex align-items-center justify-content-between mb-2">
                                                        <h6 className="mb-0 text-light fw-bold">Section Roster (Class Strength: <span id="rosterCount">0</span>)</h6>
                                                    </div>
                                                    <p id="studentManagementNote" className="small text-muted mb-2"></p>


                                                    <div id="addStudentCard" className="card card-body bg-secondary  border-0 mb-3 d-none">
                                                        <h6 className="fw-bold text-warning mb-2">Register New Student</h6>
                                                        <form id="addStudentForm" onSubmit={(event) => window.handleAddStudent(event)} >
                                                            <div className="row g-2 mb-2">
                                                                <div className="col-md-4">
                                                                    <label className="form-label small">Name <span className="text-danger">*</span></label>
                                                                    <input type="text" id="rsFirstName" className="form-control form-control-sm bg-dark text-white" required placeholder="e.g. Renius K" />
                                                                </div>
                                                                <div className="col-md-4">
                                                                    <label className="form-label small">Roll Number <span className="text-danger">*</span></label>
                                                                    <input type="text" id="rsLastName" className="form-control form-control-sm bg-dark text-white" required placeholder="e.g. 24CS001" />
                                                                </div>
                                                                <div className="col-md-4">
                                                                    <label className="form-label small">Register Number <span className="text-danger">*</span></label>
                                                                    <input
                                                                        type="text"
                                                                        id="rsRegNo"
                                                                        inputMode="numeric"
                                                                        minLength={12}
                                                                        maxLength={12}
                                                                        pattern="\d{12}"
                                                                        title="Register Number must be a 12-digit integer number"
                                                                        onInput={(e) => { e.target.value = e.target.value.replace(/\D/g, '').slice(0, 12); }}
                                                                        className="form-control form-control-sm bg-dark text-white"
                                                                        required
                                                                        placeholder="e.g. 718124230001"
                                                                    />
                                                                </div>
                                                            </div>
                                                            <div className="row g-2 mb-2">
                                                                <div className="col-md-4">
                                                                    <label className="form-label small">Personal Email <span className="text-danger">*</span></label>
                                                                    <input type="email" id="rsEmail" className="form-control form-control-sm bg-dark text-white" required />
                                                                </div>
                                                                <div className="col-md-4">
                                                                    <label className="form-label small">College Email <span className="text-danger">*</span></label>
                                                                    <input type="email" id="rsCollegeEmail" className="form-control form-control-sm bg-dark text-white" required />
                                                                </div>
                                                                <div className="col-md-4">
                                                                    <label className="form-label small">Mobile Number <span className="text-danger">*</span></label>
                                                                    <input type="tel" id="rsPhone" className="form-control form-control-sm bg-dark text-white" required />
                                                                </div>
                                                            </div>
                                                            <div className="row g-2 mb-2">
                                                                <div className="col-md-4">
                                                                    <label className="form-label small">Parent 1 Mobile <span className="text-danger">*</span></label>
                                                                    <input type="tel" id="rsParentPhone1" className="form-control form-control-sm bg-dark text-white" required />
                                                                </div>
                                                                <div className="col-md-4">
                                                                    <label className="form-label small">Parent 2 Mobile <span className="text-muted">(Optional)</span></label>
                                                                    <input type="tel" id="rsParentPhone2" className="form-control form-control-sm bg-dark text-white" />
                                                                </div>
                                                                <div className="col-md-4">
                                                                    <label className="form-label small">Resident Type <span className="text-danger">*</span></label>
                                                                    <select id="rsResidentType" className="form-select form-select-sm bg-dark text-white border-secondary" required onChange={(e) => {
                                                                        const el = document.getElementById('rsHostelFields');
                                                                        if (el) el.classList.toggle('d-none', e.target.value !== 'Hosteller');
                                                                    }}>
                                                                        <option value="">Select...</option>
                                                                        <option value="Hosteller">Hosteller</option>
                                                                        <option value="Day Scholar">Day Scholar</option>
                                                                    </select>
                                                                </div>
                                                            </div>
                                                            <div id="rsHostelFields" className="row g-2 mb-2 d-none">
                                                                <div className="col-md-6">
                                                                    <label className="form-label small">Hostel Block</label>
                                                                    <input type="text" id="rsHostelBlock" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. A Block" />
                                                                </div>
                                                                <div className="col-md-6">
                                                                    <label className="form-label small">Room Number</label>
                                                                    <input type="text" id="rsRoomNumber" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. 204" />
                                                                </div>
                                                            </div>
                                                            <div className="row g-2 mb-3">
                                                                <div className="col-md-3">
                                                                    <label className="form-label small">Department <span className="text-danger">*</span></label>
                                                                    <input type="text" id="rsDept" list="deptDatalist" className="form-control form-control-sm bg-dark text-white border-secondary" required placeholder="e.g. CSE" autoComplete="off" />
                                                                </div>
                                                                <div className="col-md-3">
                                                                    <label className="form-label small">Class <span className="text-danger">*</span></label>
                                                                    <input type="text" id="rsCourse" list="courseDatalist" className="form-control form-control-sm bg-dark text-white border-secondary" required placeholder="e.g. BTECH-CSE" autoComplete="off" />
                                                                </div>
                                                                <div className="col-md-3">
                                                                    <label className="form-label small">Section <span className="text-danger">*</span></label>
                                                                    <input type="text" id="rsSection" list="sectionDatalist" className="form-control form-control-sm bg-dark text-white border-secondary" required placeholder="e.g. II CSE C" autoComplete="off" />
                                                                </div>
                                                                <div className="col-md-3">
                                                                    <label className="form-label small">Semester <span className="text-danger">*</span></label>
                                                                    <input type="number" id="rsSemester" className="form-control form-control-sm bg-dark text-white" required min="1" max="8" defaultValue="3" />
                                                                </div>
                                                            </div>
                                                            <button type="submit" className="btn btn-sm btn-warning font-semibold"><i className="fa-solid fa-check me-1"></i> Save Student</button>
                                                        </form>
                                                    </div>

                                                    <div className="table-responsive" style={{ maxHeight: "350px", overflowY: "auto" }}>
                                                        <table className="table table-dark table-striped table-hover align-middle text-sm mb-0">
                                                            <thead>
                                                                <tr>
                                                                    <th>Register Number</th>
                                                                    <th>Roll Number</th>
                                                                    <th>Name</th>
                                                                    <th>Department & Sec</th>
                                                                    <th>Email</th>
                                                                    <th>Phone (SMS)</th>
                                                                    <th className="text-center">Action</th>
                                                                </tr>
                                                            </thead>
                                                            <tbody id="enrolledStudentsRosterBody">
                                                                <tr><td colSpan="7" className="text-center text-muted">Select filters to view students</td></tr>
                                                            </tbody>
                                                        </table>
                                                    </div>

                                                </div>



                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="manageSectionsModal" tabIndex="-1">
                                    <div className="modal-dialog modal-lg modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-info fw-bold"><i className="fa-solid fa-folder-tree me-2"></i> Manage Sections</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <div className="row g-3">
                                                    <div className="col-md-6">
                                                        <div className="card card-body bg-secondary border-0">
                                                            <h6 className="fw-bold text-info"><i className="fa-solid fa-folder-plus me-1"></i> Add New Section</h6>
                                                            <form id="addSectionForm" onSubmit={(event) => window.handleAddSection(event)} >
                                                                <div className="mb-2">
                                                                    <label className="form-label small">Department <span className="text-danger">*</span></label>
                                                                    <input type="text" id="secDept" list="secDeptList" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. CSE" required autoComplete="off" />
                                                                    <datalist id="secDeptList">
                                                                        <option value="CSE">CSE - Computer Science & Engg</option>
                                                                        <option value="IT">IT - Information Technology</option>
                                                                        <option value="AIDS">AI&DS - Artificial Intelligence & DS</option>
                                                                        <option value="ECE">ECE - Electronics & Comm</option>
                                                                        <option value="EEE">EEE - Electrical & Electronics</option>
                                                                        <option value="MECH">MECH - Mechanical Engg</option>
                                                                    </datalist>
                                                                </div>
                                                                <div className="mb-2">
                                                                    <label className="form-label small">Section Name</label>
                                                                    <input type="text" id="secName" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. II CSE D" required />
                                                                </div>
                                                                <div className="mb-2">
                                                                    <label className="form-label small">Assigned Classroom</label>
                                                                    <input type="text" id="secClassroom" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. SF 05" required />
                                                                </div>
                                                                <div className="mb-2">
                                                                    <label className="form-label small">Max Capacity</label>
                                                                    <input type="number" id="secCapacity" min="0" max="80" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Max 80" defaultValue="60" required />
                                                                </div>
                                                                <button type="submit" className="btn btn-sm btn-info w-100 font-semibold"><i className="fa-solid fa-plus me-1"></i> Create Section</button>
                                                            </form>
                                                        </div>
                                                    </div>
                                                    <div className="col-md-6">
                                                        <div className="card card-body bg-secondary border-0">
                                                            <ul className="list-group list-group-flush rounded bg-dark" id="sectionsList">
                                                            </ul>
                                                        </div>
                                                    </div>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="viewSectionsModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-info fw-bold"><i className="fa-solid fa-folder-tree me-2"></i> Enrolled Sections, Classes, Departments &amp; Venues</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body p-3">
                                                <div className="alert alert-info py-2 small mb-3">
                                                    <i className="fa-solid fa-eye me-2"></i>Read-only directory of Sections, Classes, Departments, and Venues enrolled by the Administrator.
                                                </div>

                                                <h6 className="fw-bold text-warning mb-2"><i className="fa-solid fa-building-columns me-2"></i>Enrolled Departments</h6>
                                                <div id="viewEnrolledDeptsBadges" className="d-flex flex-wrap gap-2 mb-3">
                                                    <span className="text-muted small">Loading departments...</span>
                                                </div>

                                                <h6 className="fw-bold text-info mb-2"><i className="fa-solid fa-school me-2"></i>Enrolled Sections &amp; Classes</h6>
                                                <div className="table-responsive mb-3">
                                                    <table className="table table-dark table-striped table-hover align-middle small mb-0">
                                                        <thead>
                                                            <tr>
                                                                <th>#</th>
                                                                <th>Section</th>
                                                                <th>Class</th>
                                                                <th>Department</th>
                                                                <th>Venue / Classroom</th>
                                                                <th>Year / Sem</th>
                                                            </tr>
                                                        </thead>
                                                        <tbody id="viewEnrolledSectionsTableBody">
                                                            <tr><td colSpan={6} className="text-center text-muted py-3">Loading sections...</td></tr>
                                                        </tbody>
                                                    </table>
                                                </div>

                                                <h6 className="fw-bold text-success mb-2"><i className="fa-solid fa-map-location-dot me-2"></i>Enrolled Venues (Classrooms &amp; Labs)</h6>
                                                <div className="table-responsive">
                                                    <table className="table table-dark table-striped table-hover align-middle small mb-0">
                                                        <thead>
                                                            <tr>
                                                                <th>#</th>
                                                                <th>Venue</th>
                                                                <th>Building</th>
                                                                <th>Type</th>
                                                                <th>Capacity</th>
                                                            </tr>
                                                        </thead>
                                                        <tbody id="viewEnrolledVenuesBody">
                                                            <tr><td colSpan={5} className="text-center text-muted py-3">Loading venues...</td></tr>
                                                        </tbody>
                                                    </table>
                                                </div>
                                                <ul className="list-group list-group-flush rounded bg-dark d-none" id="sectionsListOnly"></ul>
                                            </div>
                                            <div className="modal-footer border-secondary">
                                                <button type="button" className="btn btn-sm btn-secondary" data-bs-dismiss="modal">Close</button>
                                            </div>
                                        </div>
                                    </div>
                                </div>




                                <div className="modal fade" id="facultyDetailsModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-primary fw-bold"><i className="fa-solid fa-chalkboard-user me-2"></i>Faculty Details</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <div className="alert alert-info py-2 small">Faculty can view all faculty college email details here. You can edit only your own college email details. College Mail ID is compulsory.</div>
                                                <div className="table-responsive">
                                                    <table className="table table-dark table-striped table-hover align-middle small">
                                                        <thead><tr><th>Faculty</th><th>Department</th><th>Username</th><th>College Mail ID</th><th>Action</th></tr></thead>
                                                        <tbody id="facultyDetailsBody"></tbody>
                                                    </table>
                                                </div>

                                                <hr className="border-secondary my-4" />
                                                <h5 className="text-warning fw-bold mb-3">Enrolled Student Contact Details</h5>
                                                <div id="studentContactDetailsPanel" className="table-responsive mb-4" style={{ maxHeight: "300px", overflowY: "auto" }}>
                                                    <table className="table table-dark table-striped table-hover text-sm mb-0">
                                                        <thead>
                                                            <tr>
                                                                <th>Register Number</th>
                                                                <th>Roll Number</th>
                                                                <th>Name</th>
                                                                <th>Department & Sec</th>
                                                                <th>Email</th>
                                                                <th>Phone (SMS)</th>
                                                                <th>Resident Type</th>
                                                                <th className="text-center">Action</th>
                                                            </tr>
                                                        </thead>
                                                        <tbody id="studentRosterBody">

                                                        </tbody>
                                                    </table>
                                                </div>

                                                <div id="adminCredentialsPanel" className="mb-4 d-none">
                                                    <h6 className="text-danger fw-bold border-bottom border-secondary pb-2">Admin Only — Faculty Usernames & Passwords</h6>
                                                    <div className="table-responsive" style={{ maxHeight: "220px", overflowY: "auto" }}><table className="table table-dark table-striped table-hover text-sm mb-0"><thead><tr><th>Faculty</th><th>Department</th><th>Username</th><th>Password</th></tr></thead><tbody id="facultyCredentialsBody"></tbody></table></div>
                                                </div>
                                                <div id="facultyEmailDirectoryPanel" className="mb-4 d-none">
                                                    <h6 id="facultyEmailDirectory" className="text-info fw-bold border-bottom border-secondary pb-2">Faculty Email Directory — Faculty & Admin Only</h6>
                                                    <p className="small text-muted mb-2">College Mail ID is compulsory for every faculty member. Students cannot access this directory.</p>
                                                    <div className="table-responsive" style={{ maxHeight: "240px", overflowY: "auto" }}>
                                                        <table className="table table-dark table-striped table-hover text-sm mb-0">
                                                            <thead><tr><th>Faculty</th><th>Department</th><th>Username</th><th>College Mail ID</th><th>Action</th></tr></thead>
                                                            <tbody id="facultyEmailDirectoryBody"></tbody>
                                                        </table>
                                                    </div>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>


                                {isFaculty && (
                                    <>
                                <div className="modal fade" id="classAdvisorLoginModal" tabIndex="-1">
                                    <div className="modal-dialog modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-warning fw-bold"><i className="fa-solid fa-user-tie me-2"></i>Class Advisor / Tutor Login</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <div className="alert alert-info py-2 small">Enter your own <strong>Faculty Username</strong> and <strong>Faculty Password</strong> (verified once per dashboard session). Only the assigned <strong>Class Advisor</strong> or <strong>Tutor</strong> for a class can access its Class Advisor View.</div>
                                                <form id="classAdvisorLoginForm" onSubmit={(event) => window.handleClassAdvisorLogin(event)} >
                                                    <div className="mb-3">
                                                        <label className="form-label small">Faculty Username</label>
                                                        <input id="advisorLoginUsername" className="form-control bg-dark text-white border-secondary" autoComplete="username" placeholder="e.g. fkeerj012345" required />
                                                    </div>
                                                    <div className="mb-3">
                                                        <label className="form-label small">Faculty Password</label>
                                                        <input id="advisorLoginPassword" type="password" className="form-control bg-dark text-white border-secondary" autoComplete="current-password" placeholder="Enter your faculty password" required />
                                                    </div>
                                                    <button className="btn btn-warning w-100 fw-bold" type="submit"><i className="fa-solid fa-right-to-bracket me-1"></i> Verify &amp; Open Class Advisor View</button>
                                                </form>
                                            </div>
                                        </div>
                                    </div>
                                </div>


                                <div className="modal fade" id="classAdvisorViewModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <div>
                                                    <h5 className="modal-title text-warning fw-bold"><i className="fa-solid fa-user-tie me-2"></i>Class Advisor Student Details</h5>
                                                    <div id="classAdvisorViewSubtitle" className="small text-muted"></div>
                                                </div>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <div id="classAdvisorStudentsBody"></div>
                                            </div>
                                        </div>
                                    </div>
                                </div>
                                    </>
                                )}

                                <div className="modal fade" id="publishClassFilesModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <div>
                                                    <h5 className="modal-title text-info fw-bold"><i className="fa-solid fa-file-arrow-up me-2"></i>Publish PDF / Image File to Students (Class Only)</h5>
                                                    <div id="publishClassFilesSubtitle" className="small text-muted">Any subject-handling faculty or Class Advisor can publish PDFs/images to a selected Class, Year, Dept &amp; Section.</div>
                                                </div>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <div id="facultyPublishDocsBody"></div>
                                            </div>
                                        </div>
                                    </div>
                                </div>




                                <div className="modal fade" id="studentProfileModal" tabIndex="-1">
                                    <div className="modal-dialog modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-success fw-bold"><i className="fa-solid fa-id-card me-2"></i> My Student Details</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body" id="studentProfileBody"></div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="facultyProfileModal" tabIndex="-1">
                                    <div className="modal-dialog modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-info fw-bold"><i className="fa-solid fa-chalkboard-user me-2"></i> My Faculty Details</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body" id="facultyProfileBody"></div>
                                        </div>
                                    </div>
                                </div>


                                <div className="modal fade" id="adminResourcesModal" tabIndex="-1">
                                    <div className="modal-dialog modal-lg modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-info fw-bold"><i className="fa-solid fa-database me-2"></i> Admin Resource Management</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <div className="alert alert-warning py-2 small">
                                                    <i className="fa-solid fa-lock me-1"></i>
                                                    Only the Admin account can add or remove subjects, classes and venues. Changes are saved in this browser.
                                                </div>
                                                <ul className="nav nav-tabs border-secondary mb-3">
                                                    <li className="nav-item"><button className="nav-link active text-info" data-bs-toggle="tab" data-bs-target="#resourceSubjectsView">View Subjects</button></li>
                                                    <li className="nav-item"><button className="nav-link text-success" data-bs-toggle="tab" data-bs-target="#resourceSubjectsAdd">Add Subject</button></li>
                                                </ul>
                                                <div className="tab-content">
                                                    <div className="tab-pane fade show active" id="resourceSubjectsView">
                                                        <div className="table-responsive"><table className="table table-dark table-striped table-sm"><thead><tr><th>Subject Code</th><th>Subject Name</th><th>Faculty incharge</th><th>Venue</th><th>Action</th></tr></thead><tbody id="adminSubjectsList"></tbody></table></div>
                                                    </div>
                                                    <div className="tab-pane fade" id="resourceSubjectsAdd">
                                                        <form id="addSubjectForm" onSubmit={(event) => window.handleAddSubject(event)} className="row g-2 mb-3">
                                                            <div className="col-md-3">
                                                                <label className="form-label small mb-1">Subject Code</label>
                                                                <input id="newSubjectCode" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Course code" required />
                                                            </div>
                                                            <div className="col-md-3">
                                                                <label className="form-label small mb-1">Subject Name</label>
                                                                <input id="newSubjectTitle" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Subject title" required />
                                                            </div>
                                                            <div className="col-md-3">
                                                                <label className="form-label small mb-1">Faculty incharge</label>
                                                                <input id="newSubjectFaculty" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Faculty incharge" required />
                                                            </div>
                                                            <div className="col-md-3">
                                                                <label className="form-label small mb-1">Venue</label>
                                                                <input id="newSubjectVenue" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Venue" />
                                                            </div>
                                                            <div className="col-md-12 mt-2 d-flex justify-content-end gap-2">
                                                                <button type="button" className="btn btn-sm btn-outline-info" onClick={() => window.downloadAdminSubjectExcel && window.downloadAdminSubjectExcel()} style={{ whiteSpace: 'nowrap' }}>
                                                                    <i className="fa-solid fa-file-arrow-down me-1"></i> Download Excel
                                                                </button>
                                                                <input type="file" id="importAdminSubjectExcelInput" accept=".xlsx, .xls, .csv" style={{ display: "none" }} onChange={(e) => window.importAdminSubjectExcel && window.importAdminSubjectExcel(e)} />
                                                                <button type="button" className="btn btn-sm btn-outline-success" onClick={() => document.getElementById('importAdminSubjectExcelInput').click()} style={{ whiteSpace: 'nowrap' }}>
                                                                    <i className="fa-solid fa-file-excel me-1"></i> Import Excel
                                                                </button>
                                                                <button className="btn btn-sm btn-info" type="submit"><i className="fa-solid fa-plus me-1"></i>Add Subject</button>
                                                            </div>
                                                        </form>
                                                    </div>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                {/* Timetable Defaults Standalone Modal */}
                                <div className="modal fade" id="timetableDefaultsModal" tabIndex="-1">
                                    <div className="modal-dialog modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-warning fw-bold"><i className="fa-solid fa-calendar-days me-2"></i> Timetable Defaults</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <h6 className="text-warning fw-bold border-bottom border-secondary pb-2">Global Timetable Information</h6>
                                                <form id="editBatchSemFormStandalone" onSubmit={(e) => { e.preventDefault(); window.saveBatchSemEdit(); }} className="row g-2 mb-3">
                                                    <div className="col-md-4">
                                                        <label className="form-label small mb-1">Batch Start Year</label>
                                                        <input type="number" id="modalBatchInputStandalone" className="form-control form-control-sm bg-dark text-white border-secondary" min="2020" max="3000" defaultValue="2024" />
                                                    </div>
                                                    <div className="col-md-4">
                                                        <label className="form-label small mb-1">Year</label>
                                                        <select id="modalYearSelectStandalone" className="form-select form-select-sm bg-dark text-white border-secondary" defaultValue="III Year">
                                                            <option value="I Year">I Year</option>
                                                            <option value="II Year">II Year</option>
                                                            <option value="III Year">III Year</option>
                                                            <option value="IV Year">IV Year</option>
                                                        </select>
                                                    </div>
                                                    <div className="col-md-4">
                                                        <label className="form-label small mb-1">Semester</label>
                                                        <select id="modalSemSelectStandalone" className="form-select form-select-sm bg-dark text-white border-secondary" defaultValue="III Semester">
                                                            <option value="I Semester">I Semester</option>
                                                            <option value="II Semester">II Semester</option>
                                                            <option value="III Semester">III Semester</option>
                                                            <option value="IV Semester">IV Semester</option>
                                                            <option value="V Semester">V Semester</option>
                                                            <option value="VI Semester">VI Semester</option>
                                                            <option value="VII Semester">VII Semester</option>
                                                            <option value="VIII Semester">VIII Semester</option>
                                                        </select>
                                                    </div>
                                                    <div className="col-md-4">
                                                        <label className="form-label small mb-1">Academic Year</label>
                                                        <input type="text" id="modalAcademicYearStandalone" className="form-control form-control-sm bg-dark text-white border-secondary" defaultValue="2026 - 2027" placeholder="e.g. 2026 - 2027" />
                                                    </div>
                                                    <div className="col-12 mt-2">
                                                        <button type="submit" className="btn btn-sm btn-warning w-100 fw-bold"><i className="fa-solid fa-floppy-disk me-1"></i> Save Default Details</button>
                                                    </div>
                                                </form>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="adminVenuesModal" tabIndex="-1">
                                    <div className="modal-dialog modal-lg modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-success fw-bold"><i className="fa-solid fa-map-location-dot me-2"></i> Admin Resource Management (Venues)</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <ul className="nav nav-tabs border-secondary mb-3">
                                                    <li className="nav-item"><button className="nav-link active text-success" data-bs-toggle="tab" data-bs-target="#resourceVenuesView">View Venues</button></li>
                                                    <li className="nav-item"><button className="nav-link text-info" data-bs-toggle="tab" data-bs-target="#resourceVenuesAdd">Add Venue</button></li>
                                                </ul>
                                                <div className="tab-content">
                                                    <div className="tab-pane fade show active" id="resourceVenuesView">
                                                        <div className="list-group" id="adminVenuesList"></div>
                                                    </div>
                                                    <div className="tab-pane fade" id="resourceVenuesAdd">
                                                        <form id="adminVenueForm" onSubmit={(event) => window.handleAddVenue(event)} className="row g-2 mb-3">
                                                            <div className="col-md-4">
                                                                <label className="form-label small mb-1">Venue Name</label>
                                                                <input id="newVenueName" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Venue name" required />
                                                            </div>
                                                            <div className="col-md-3">
                                                                <label className="form-label small mb-1">Type</label>
                                                                <input id="newVenueType" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Type (Class/Lab)" />
                                                            </div>
                                                            <div className="col-md-2">
                                                                <label className="form-label small mb-1">Block</label>
                                                                <input id="newVenueBlock" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Block" />
                                                            </div>
                                                            <div className="col-md-1">
                                                                <label className="form-label small mb-1">Capacity</label>
                                                                <input id="newVenueCapacity" type="number" min="1" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Cap." />
                                                            </div>
                                                            <div className="col-md-12 mt-2 d-flex justify-content-end gap-2">
                                                                <button type="button" className="btn btn-sm btn-outline-info" onClick={() => window.downloadAdminVenueExcel && window.downloadAdminVenueExcel()} style={{ whiteSpace: 'nowrap' }}>
                                                                    <i className="fa-solid fa-file-arrow-down me-1"></i> Download Excel
                                                                </button>
                                                                <input type="file" id="importAdminVenueExcelInput" accept=".xlsx, .xls, .csv" style={{ display: "none" }} onChange={(e) => window.importAdminVenueExcel && window.importAdminVenueExcel(e)} />
                                                                <button type="button" className="btn btn-sm btn-outline-success" onClick={() => document.getElementById('importAdminVenueExcelInput').click()} style={{ whiteSpace: 'nowrap' }}>
                                                                    <i className="fa-solid fa-file-excel me-1"></i> Import Excel
                                                                </button>
                                                                <button className="btn btn-sm btn-success" type="submit"><i className="fa-solid fa-plus me-1"></i>Add Venue</button>
                                                            </div>
                                                        </form>
                                                    </div>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="studentDayNotificationModal" tabIndex="-1">
                                    <div className="modal-dialog modal-lg modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-info fw-bold"><i className="fa-solid fa-bell me-2"></i> Day / Period Notifications</h5>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body">
                                                <div id="periodNotificationsList"></div>
                                                <div id="periodNotificationAdminForm" className="d-none border-top border-secondary pt-3 mt-3">
                                                    <h6 className="text-warning">Add Notification</h6>
                                                    <form onSubmit={(event) => window.handlePeriodNotification(event)}>
                                                        <div className="row g-2">
                                                            <div className="col-md-3">
                                                                <label className="form-label small mb-1">Day</label>
                                                                <select id="pnDay" className="form-select form-select-sm bg-dark text-white border-secondary">
                                                                    <option>Monday</option><option>Tuesday</option><option>Wednesday</option><option>Thursday</option><option>Friday</option><option>Saturday</option>
                                                                </select>
                                                            </div>
                                                            <div className="col-md-3">
                                                                <label className="form-label small mb-1">Period</label>
                                                                <input id="pnPeriod" type="number" min="1" max="7" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Period" required />
                                                            </div>
                                                            <div className="col-md-3">
                                                                <label className="form-label small mb-1">Subject</label>
                                                                <input id="pnSubject" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Subject" required />
                                                            </div>
                                                            <div className="col-md-3">
                                                                <label className="form-label small mb-1">Faculty</label>
                                                                <input id="pnStaff" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Faculty" required />
                                                            </div>
                                                            <div className="col-md-4">
                                                                <label className="form-label small mb-1">Department</label>
                                                                <input id="pnDepartment" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Department" required />
                                                            </div>
                                                            <div className="col-md-4">
                                                                <label className="form-label small mb-1">Year and Section</label>
                                                                <input id="pnYearSection" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Year and Section" required />
                                                            </div>
                                                            <div className="col-md-4">
                                                                <label className="form-label small mb-1">Venue</label>
                                                                <input id="pnVenue" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Venue" required />
                                                            </div>
                                                            <div className="col-12 mt-3 text-end">
                                                                <button className="btn btn-sm btn-info">Save Notification</button>
                                                            </div>
                                                        </div>
                                                    </form>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>



                                <div className="modal fade" id="substitutionModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-warning fw-bold"><i className="fa-solid fa-people-arrows me-2"></i> Staff Availability &amp; Period Substitution</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <p className="small text-muted mb-3">If a teacher is absent or on other duty, mark them unavailable, then assign an available staff member to cover a specific period — <strong>for today only</strong>. It automatically reverts to the original timetable from tomorrow onward.</p>

                                                <ul className="nav nav-tabs border-secondary mb-3" id="substTabs">
                                                    <li className="nav-item">
                                                        <button className="nav-link active text-info" data-bs-toggle="tab" data-bs-target="#tabStaffAvailability">Staff Availability</button>
                                                    </li>
                                                    <li className="nav-item">
                                                        <button className="nav-link text-warning" data-bs-toggle="tab" data-bs-target="#tabArrangeSub">Arrange Substitution (Today)</button>
                                                    </li>
                                                    {!isAdmin && (
                                                        <li className="nav-item" id="myLeaveTabLi">
                                                            <button id="myLeaveTabBtn" className="nav-link text-success" data-bs-toggle="tab" data-bs-target="#tabMyLeave">My Leave &amp; Coverage Requests</button>
                                                        </li>
                                                    )}
                                                </ul>

                                                <div className="tab-content">

                                                    <div className="tab-pane fade show active" id="tabStaffAvailability">
                                                        <div className="table-responsive" style={{ maxHeight: "320px", overflowY: "auto" }}>
                                                            <table className="table table-dark table-striped table-hover text-sm mb-0">
                                                                <thead>
                                                                    <tr>
                                                                        <th>Staff Name</th>
                                                                        <th>Department</th>
                                                                        <th>Status</th>
                                                                        <th className="text-center">Toggle</th>
                                                                    </tr>
                                                                </thead>
                                                                <tbody id="staffAvailabilityBody">

                                                                </tbody>
                                                            </table>
                                                        </div>
                                                    </div>


                                                    <div className="tab-pane fade" id="tabArrangeSub">
                                                        <div className="alert alert-secondary py-2 px-3 small mb-3">
                                                            <i className="fa-solid fa-calendar-day me-1"></i> Applying to: <strong id="substTodayLabel">Today</strong>{isAdmin ? (<>, section <strong id="substSectionLabel"></strong> — change the filter at the top of the page first if you need a different section.</>) : (<> — <span id="substSectionLabel" className="fw-semibold"></span> showing <strong>your own periods only</strong>. Only students of that class are notified via email &amp; Period Notifications.</>)}
                                                        </div>
                                                        <form id="arrangeSubForm" onSubmit={(event) => window.handleArrangeSubstitution(event)} >
                                                            <div className="mb-2">
                                                                <label className="form-label small">Period to Cover</label>
                                                                <select id="subPeriodSelect" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.onSubPeriodChange()} required>

                                                                </select>
                                                            </div>
                                                            <div className="mb-2">
                                                                <label className="form-label small">Original Faculty</label>
                                                                <input type="text" id="subOriginalFaculty" className="form-control form-control-sm bg-dark text-white border-secondary" readOnly />
                                                            </div>
                                                            <div className="mb-2">
                                                                <label className="form-label small">Substitute Selection Choice</label>
                                                                <div className="row g-2">
                                                                    <div className="col-md-7">
                                                                        <select id="subFacultyFilterMode" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.onSubFilterModeOrClassChange?.()}>
                                                                            <option value="SAME_SUBJECT">1. Same Subject Handling Faculty</option>
                                                                            <option value="CLASS_FACULTY">2. Class Handling Faculty (by Student Class TT)</option>
                                                                        </select>
                                                                    </div>
                                                                    <div className="col-md-5 d-none" id="subClassFilterWrap">
                                                                        <select id="subClassFacultySectionSelect" className="form-select form-select-sm bg-dark text-info border-secondary" onChange={() => window.onSubFilterModeOrClassChange?.()}>
                                                                        </select>
                                                                    </div>
                                                                </div>
                                                            </div>
                                                            <div className="mb-2">
                                                                <label className="form-label small">Substitute Faculty (<span id="subFacultyFilterHint">Same subject handling faculty</span>)</label>
                                                                <select id="subSubstituteFaculty" className="form-select form-select-sm bg-dark text-white border-secondary" required>

                                                                </select>
                                                            </div>
                                                            <div className="row g-2 mb-2">
                                                                <div className="col-md-3">
                                                                    <label className="form-label small">Department</label>
                                                                    <input type="text" id="subDepartment" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Department" />
                                                                </div>
                                                                <div className="col-md-3">
                                                                    <label className="form-label small">Year</label>
                                                                    <input type="text" id="subYear" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Year" />
                                                                </div>
                                                                <div className="col-md-3">
                                                                    <label className="form-label small">Section</label>
                                                                    <input type="text" id="subSection" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Section" />
                                                                </div>
                                                                <div className="col-md-3">
                                                                    <label className="form-label small">Venue</label>
                                                                    <input type="text" id="subVenue" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Venue" />
                                                                </div>
                                                            </div>
                                                            <div className="mb-2">
                                                                <label className="form-label small">Reason (optional)</label>
                                                                <input type="text" id="subReason" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. On leave, Placement duty" />
                                                            </div>
                                                            <button type="submit" className="btn btn-sm btn-warning fw-bold"><i className="fa-solid fa-right-left me-1"></i> Assign Substitute for Today</button>
                                                        </form>

                                                        <hr className="border-secondary" />
                                                        <h6 className="fw-bold text-info mb-2">Today's Active Substitutions (this section)</h6>
                                                        <ul className="list-group list-group-flush rounded bg-dark" id="todaysSubstitutionsList">

                                                        </ul>
                                                        {isFaculty && (
                                                            <div className="mt-3 d-flex justify-content-end">
                                                                <button type="button" id="openSubFormFromModalBtn" className="btn btn-sm btn-outline-warning fw-semibold" onClick={() => window.openFacultyLeaveSubFormModal?.()}>
                                                                    <i className="fa-solid fa-file-pdf me-1"></i> Generate Leave / Sub Form (PDF / Image)
                                                                </button>
                                                            </div>
                                                        )}
                                                    </div>


                                                    <div className="tab-pane fade" id="tabMyLeave">
                                                        <div className="mb-2">
                                                            <label className="form-label small">{isFaculty ? 'Logged-in Faculty (Self Only)' : 'Who are you in the staff directory?'}</label>
                                                            <select id="myStaffIdentitySelect" className="form-select form-select-sm bg-dark text-white border-secondary" disabled={isFaculty} onChange={() => window.onStaffIdentityChange()} >
                                                                <option value="">-- Select your name --</option>

                                                            </select>
                                                            <div className="form-text text-muted">{isFaculty ? 'Locked to your account — submit single-day, earlier, or long leave and optionally arrange substitutions for your own periods.' : 'Remembered for next time you log in.'}</div>
                                                        </div>
                                                        <div className="row g-2 mb-2 align-items-end">
                                                            <div className="col-md-4">
                                                                <label className="form-label small mb-1">Leave From Date</label>
                                                                <input type="date" id="leaveFromDateInput" className="form-control form-control-sm bg-dark text-white border-secondary" onChange={() => window.onLeaveDateRangeChange?.('from')} />
                                                            </div>
                                                            <div className="col-md-4">
                                                                <label className="form-label small mb-1">Leave To Date <span className="text-muted">(same date for 1 day, or later for long leave)</span></label>
                                                                <input type="date" id="leaveToDateInput" className="form-control form-control-sm bg-dark text-white border-secondary" onChange={() => window.onLeaveDateRangeChange?.('to')} />
                                                            </div>
                                                            <div className="col-md-4 d-flex gap-2 align-items-center flex-wrap">
                                                                <button type="button" className="btn btn-sm btn-outline-info" onClick={() => window.setLeavePlannerToday?.()}>
                                                                    <i className="fa-solid fa-calendar-day me-1"></i> Today
                                                                </button>
                                                                <span id="leaveDateRangeSummaryBadge" className="badge bg-secondary">1 Day</span>
                                                            </div>
                                                        </div>
                                                        <div className="mb-3">
                                                            <label className="form-label small">Reason <span className="text-muted">(recommended — shown on Leave Form)</span></label>
                                                            <input type="text" id="leaveReasonInput" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. Medical leave, personal work, FDP / seminar" />
                                                            <div id="leaveActionBtnGroup" className="mt-2 d-flex gap-2 flex-wrap align-items-center"></div>
                                                        </div>

                                                        {isFaculty && (
                                                            <div className="card bg-dark border-secondary mb-3" id="leavePeriodsPlannerCard">
                                                                <div className="card-header border-secondary py-2 d-flex justify-content-between align-items-center flex-wrap gap-2">
                                                                    <span className="fw-bold text-info small">
                                                                        <i className="fa-solid fa-calendar-week me-1"></i> Scheduled Periods for Selected Leave Date(s)
                                                                    </span>
                                                                    <small className="text-muted">Optionally pick a substitute faculty per period, or leave blank to generate a Leave Form alone.</small>
                                                                </div>
                                                                <div className="card-body p-2">
                                                                    <div id="leavePeriodsPlannerContainer" className="small text-muted">
                                                                        Select a date above to view your scheduled periods.
                                                                    </div>
                                                                    <div className="mt-2 d-flex gap-2 flex-wrap justify-content-end">
                                                                        <button type="button" id="saveLeaveOnlyAndFormBtn" className="btn btn-sm btn-outline-warning fw-semibold" onClick={() => window.submitPlannedFacultyLeave?.(false)}>
                                                                            <i className="fa-solid fa-file-lines me-1"></i> Save Leave Alone &amp; Generate Form
                                                                        </button>
                                                                        <button type="button" id="saveLeaveWithSubsAndFormBtn" className="btn btn-sm btn-warning fw-bold text-dark" onClick={() => window.submitPlannedFacultyLeave?.(true)}>
                                                                            <i className="fa-solid fa-check-double me-1"></i> Save Leave &amp; Substitutions &amp; Generate Form
                                                                        </button>
                                                                    </div>
                                                                </div>
                                                            </div>
                                                        )}

                                                        {isFaculty && (
                                                            <div className="mb-3" id="myScheduledLeavesSection">
                                                                <h6 className="fw-bold text-info small mb-2"><i className="fa-solid fa-calendar-check me-1"></i> My Saved Leave Dates</h6>
                                                                <ul className="list-group list-group-flush rounded bg-dark" id="myUpcomingLeavesList">

                                                                </ul>
                                                            </div>
                                                        )}

                                                        <hr className="border-secondary" />
                                                        <h6 className="fw-bold text-success mb-2"><i className="fa-solid fa-bell me-1"></i> Today's Leave &amp; Coverage Activity</h6>
                                                        <p className="small text-muted mb-2">Everyone logged in (in another browser tab) sees these updates instantly — request to cover an open period, or accept/decline requests for your own periods.</p>
                                                        <ul className="list-group list-group-flush rounded bg-dark" id="coverageRequestsList">

                                                        </ul>
                                                        {isFaculty && (
                                                            <div className="mt-3 d-flex justify-content-end">
                                                                <button type="button" id="openSubFormFromLeaveTabBtn" className="btn btn-sm btn-outline-warning fw-semibold" onClick={() => window.openFacultyLeaveSubFormModal?.()}>
                                                                    <i className="fa-solid fa-file-pdf me-1"></i> Generate Leave / Sub Form (PDF / Image)
                                                                </button>
                                                            </div>
                                                        )}
                                                    </div>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                {isFaculty && (
                                    <div className="modal fade" id="facultyLeaveSubFormModal" tabIndex="-1">
                                        <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                            <div className="modal-content bg-dark text-white border-secondary">
                                                <div className="modal-header border-secondary d-flex flex-wrap justify-content-between align-items-center gap-2">
                                                    <div>
                                                        <h5 className="modal-title text-warning fw-bold mb-0">
                                                            <i className="fa-solid fa-file-contract me-2"></i> Faculty Leave &amp; Substitution Form
                                                        </h5>
                                                        <small id="facultyLeaveSubFormAutoBadge" className="text-info d-none">Auto-generated from latest faculty leave &amp; substitutions</small>
                                                    </div>
                                                    <div className="d-flex flex-wrap align-items-center gap-2">
                                                        <select id="facultySubFormScope" className="form-select form-select-sm bg-dark text-white border-secondary" style={{ width: 'auto' }} onChange={() => window.renderFacultyLeaveSubForm?.()}>
                                                            <option value="DATE">Selected Date</option>
                                                            <option value="RANGE">Date Range (Long Leave)</option>
                                                            <option value="ALL">All Recorded</option>
                                                        </select>
                                                        <input type="date" id="facultySubFormDate" className="form-control form-control-sm bg-dark text-white border-secondary" style={{ width: 'auto' }} title="From Date" onChange={() => { const sc = document.getElementById('facultySubFormScope'); const toEl = document.getElementById('facultySubFormToDate'); if (sc && sc.value === 'ALL') sc.value = 'DATE'; if (toEl && (!toEl.value || toEl.value < document.getElementById('facultySubFormDate').value)) toEl.value = document.getElementById('facultySubFormDate').value; window.renderFacultyLeaveSubForm?.(); }} />
                                                        <span className="small text-muted">to</span>
                                                        <input type="date" id="facultySubFormToDate" className="form-control form-control-sm bg-dark text-white border-secondary" style={{ width: 'auto' }} title="To Date (Long Leave)" onChange={() => { const sc = document.getElementById('facultySubFormScope'); const fromEl = document.getElementById('facultySubFormDate'); const toEl = document.getElementById('facultySubFormToDate'); if (sc && fromEl && toEl && toEl.value && toEl.value !== fromEl.value) sc.value = 'RANGE'; window.renderFacultyLeaveSubForm?.(); }} />
                                                        <button type="button" className="btn btn-sm btn-outline-light" onClick={() => window.openFacultyLeaveSubFormModal?.({ keepOpen: true })} title="Refresh Form">
                                                            <i className="fa-solid fa-rotate"></i>
                                                        </button>
                                                        <button type="button" id="downloadSubFormPngBtn" className="btn btn-sm btn-info fw-semibold" onClick={() => window.downloadFacultySubFormPNG?.()}>
                                                            <i className="fa-solid fa-file-image me-1"></i> Download Image
                                                        </button>
                                                        <button type="button" id="downloadSubFormPdfBtn" className="btn btn-sm btn-danger fw-semibold" onClick={() => window.downloadFacultySubFormPDF?.()}>
                                                            <i className="fa-solid fa-file-pdf me-1"></i> Download PDF
                                                        </button>
                                                        <button type="button" id="printSubFormBtn" className="btn btn-sm btn-outline-warning" onClick={() => window.printFacultySubForm?.()}>
                                                            <i className="fa-solid fa-print me-1"></i> Print
                                                        </button>
                                                        <button type="button" className="btn-close btn-close-white ms-1" data-bs-dismiss="modal"></button>
                                                    </div>
                                                </div>
                                                <div className="modal-body bg-secondary bg-opacity-25 p-3">
                                                    <div id="facultyLeaveSubFormContainer" className="d-flex justify-content-center">
                                                        <div className="text-center text-muted py-5">Loading Leave / Substitution Form...</div>
                                                    </div>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                )}

                                {!isStudent && (
                                    <div className="modal fade" id="facultyCoverageHistoryModal" tabIndex="-1">
                                        <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                            <div className="modal-content bg-dark text-white border-secondary">
                                                <div className="modal-header border-secondary d-flex flex-wrap justify-content-between align-items-center gap-2">
                                                    <div>
                                                        <h5 id="covHistModalTitle" className="modal-title text-info fw-bold mb-0">
                                                            <i className="fa-solid fa-clock-rotate-left me-2 text-warning"></i>
                                                            {isAdmin ? 'All Faculty Substitution & Coverage History' : 'My Substitution & Coverage History'}
                                                        </h5>
                                                        <small id="covHistModalSubtitle" className="text-muted">
                                                            {isAdmin ? 'Select any faculty to view periods covered, periods substituted, and detailed history.' : 'View periods you covered and your periods covered by other faculty.'}
                                                        </small>
                                                    </div>
                                                    <div className="d-flex flex-wrap align-items-center gap-2">
                                                        {isAdmin && (
                                                            <button type="button" id="adminToggleResetCovHistBtn" className="btn btn-sm btn-outline-danger fw-semibold" onClick={() => window.toggleAdminResetCovHistPanel?.()}>
                                                                <i className="fa-solid fa-trash-can me-1"></i> Reset / Clear History
                                                            </button>
                                                        )}
                                                        <button type="button" id="covHistDownloadExcelBtn" className="btn btn-sm btn-outline-success" onClick={() => window.downloadCoverageHistoryExcel?.()}>
                                                            <i className="fa-solid fa-file-excel me-1"></i> Export Excel
                                                        </button>
                                                        <button type="button" id="covHistDownloadPdfBtn" className="btn btn-sm btn-outline-danger" onClick={() => window.downloadCoverageHistoryPDF?.()}>
                                                            <i className="fa-solid fa-file-pdf me-1"></i> Download PDF
                                                        </button>
                                                        <button type="button" className="btn btn-sm btn-outline-light" onClick={() => window.openCoverageHistoryModal?.({ keepOpen: true })} title="Refresh History">
                                                            <i className="fa-solid fa-rotate"></i>
                                                        </button>
                                                        <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                    </div>
                                                </div>
                                                <div className="modal-body">
                                                    {isAdmin && (
                                                        <div id="adminResetCoverageHistoryPanel" className="card border-danger bg-dark mb-3 d-none">
                                                            <div className="card-header border-danger py-2 d-flex justify-content-between align-items-center flex-wrap gap-2">
                                                                <span className="fw-bold text-danger small">
                                                                    <i className="fa-solid fa-broom me-2"></i>Admin DB Reset — Clear Substitution &amp; Period Coverage History
                                                                </span>
                                                                <button type="button" id="adminResetAllCovHistBtn" className="btn btn-xs btn-danger fw-semibold py-1 px-2" onClick={() => window.selectAllAndClearCoverageHistory?.()}>
                                                                    <i className="fa-solid fa-bomb me-1"></i> Select All &amp; Reset Fresh DB History
                                                                </button>
                                                            </div>
                                                            <div className="card-body py-2">
                                                                <div className="row g-2 align-items-end">
                                                                    <div className="col-md-4">
                                                                        <label className="form-label small text-warning mb-1">Select Faculty (ID — Name) or All</label>
                                                                        <select id="covHistResetFacultySelect" className="form-select form-select-sm bg-dark text-white border-danger">
                                                                            <option value="ALL">Select All Faculty History (Clear All)</option>
                                                                        </select>
                                                                    </div>
                                                                    <div className="col-md-3">
                                                                        <label className="form-label small text-muted mb-1">History Scope</label>
                                                                        <select id="covHistResetRoleScope" className="form-select form-select-sm bg-dark text-white border-secondary">
                                                                            <option value="ALL">Both (Arranged &amp; Covered)</option>
                                                                            <option value="COVERED_BY">Periods Covered By Faculty</option>
                                                                            <option value="COVERED_FOR">Substitutes Arranged (Absent)</option>
                                                                        </select>
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">From Date (Optional)</label>
                                                                        <input type="date" id="covHistResetFromDate" className="form-control form-control-sm bg-dark text-white border-secondary" />
                                                                    </div>
                                                                    <div className="col-md-3">
                                                                        <label className="form-label small text-muted mb-1">To Date (Optional)</label>
                                                                        <div className="input-group input-group-sm">
                                                                            <input type="date" id="covHistResetToDate" className="form-control bg-dark text-white border-secondary" />
                                                                            <button type="button" id="covHistResetClearDatesBtn" className="btn btn-outline-secondary" onClick={() => window.clearAdminCovHistResetDates?.()}>All Dates</button>
                                                                        </div>
                                                                    </div>
                                                                </div>
                                                                <div className="d-flex justify-content-between align-items-center flex-wrap gap-2 mt-2 pt-2 border-top border-secondary">
                                                                    <div className="form-check form-check-inline mb-0">
                                                                        <input className="form-check-input" type="checkbox" id="covHistResetIncludeLeavesCheck" />
                                                                        <label className="form-check-label small text-muted" htmlFor="covHistResetIncludeLeavesCheck">
                                                                            Also clear matching Faculty Leave &amp; Notification records (for clean fresh DB deploy)
                                                                        </label>
                                                                    </div>
                                                                    <div className="d-flex gap-2">
                                                                        <button type="button" className="btn btn-sm btn-outline-secondary" onClick={() => window.toggleAdminResetCovHistPanel?.(false)}>Close</button>
                                                                        <button type="button" id="adminResetCovHistExecuteBtn" className="btn btn-sm btn-danger fw-bold" onClick={() => window.executeAdminClearCoverageHistory?.()}>
                                                                            <i className="fa-solid fa-trash me-1"></i> Delete / Clear Selected History
                                                                        </button>
                                                                    </div>
                                                                </div>
                                                            </div>
                                                        </div>
                                                    )}
                                                    <div id="covHistAcademicCalendarBanner" className="alert alert-info py-2 px-3 mb-3 d-none small d-flex flex-wrap justify-content-between align-items-center gap-2">
                                                        <span id="covHistAcademicCalendarBannerText"></span>
                                                        <div className="d-flex flex-wrap gap-3">
                                                            <div className="form-check form-check-inline mb-0">
                                                                <input className="form-check-input" type="checkbox" id="covHistUseAssignedTtCheck" defaultChecked onChange={() => window.renderCoverageHistory?.()} />
                                                                <label className="form-check-label small" htmlFor="covHistUseAssignedTtCheck">Count assigned timetable periods only</label>
                                                            </div>
                                                            <div className="form-check form-check-inline mb-0">
                                                                <input className="form-check-input" type="checkbox" id="covHistShowExcludedCheck" onChange={() => window.renderCoverageHistory?.()} />
                                                                <label className="form-check-label small" htmlFor="covHistShowExcludedCheck">Show excluded periods</label>
                                                            </div>
                                                        </div>
                                                    </div>
                                                    <div className="row g-2 mb-3 align-items-end">
                                                        {isAdmin && (
                                                            <div className="col-lg-2 col-md-4">
                                                                <label className="form-label small text-muted mb-1">Select Faculty</label>
                                                                <select id="covHistFacultyFilter" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.renderCoverageHistory?.()}>
                                                                    <option value="ALL">All Faculty</option>
                                                                </select>
                                                            </div>
                                                        )}
                                                        <div className="col-lg-2 col-md-4">
                                                            <label className="form-label small text-muted mb-1">Filter Type</label>
                                                            <select id="covHistRoleFilter" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.renderCoverageHistory?.()}>
                                                                <option value="ALL">All Period &amp; Substitution Activity</option>
                                                                <option value="OWN_HANDLED">{isAdmin ? 'Own Scheduled Periods Covered' : 'My Own Periods Covered'}</option>
                                                                <option value="COVERED_BY">{isAdmin ? 'Substituted Periods Covered' : 'Substitutions Covered By Me'}</option>
                                                                <option value="COVERED_FOR">{isAdmin ? 'Absent Periods Substituted' : 'My Absent Periods Covered By Others'}</option>
                                                                <option value="CLASS_WISE">Periods Covered by Year / Dept / Section</option>
                                                            </select>
                                                        </div>
                                                        <div className="col-lg-2 col-md-4">
                                                            <label className="form-label small text-muted mb-1" htmlFor="covHistClassFilter">Class / Year / Dept</label>
                                                            <select id="covHistClassFilter" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.renderCoverageHistory?.()}>
                                                                <option value="ALL">All Classes</option>
                                                            </select>
                                                        </div>
                                                        <div className="col-lg-2 col-md-4">
                                                            <label className="form-label small text-muted mb-1" htmlFor="covHistDateFilter">From Date</label>
                                                            <input type="date" id="covHistDateFilter" className="form-control form-control-sm bg-dark text-white border-secondary" onChange={() => window.renderCoverageHistory?.()} />
                                                        </div>
                                                        <div className="col-lg-2 col-md-4">
                                                            <label className="form-label small text-muted mb-1" htmlFor="covHistToDateFilter">To Date</label>
                                                            <div className="input-group input-group-sm">
                                                                <input type="date" id="covHistToDateFilter" className="form-control bg-dark text-white border-secondary" onChange={() => window.renderCoverageHistory?.()} />
                                                                <button type="button" id="covHistClearDateRangeBtn" className="btn btn-outline-secondary" onClick={() => { const fromEl = document.getElementById('covHistDateFilter'); const toEl = document.getElementById('covHistToDateFilter'); if (fromEl) fromEl.value = ''; if (toEl) toEl.value = ''; window.renderCoverageHistory?.(); }}>All</button>
                                                            </div>
                                                        </div>
                                                        <div className={isAdmin ? 'col-lg-2 col-md-12' : 'col-lg-4 col-md-12'}>
                                                            <label className="form-label small text-muted mb-1">Search</label>
                                                            <input type="text" id="covHistSearchInput" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Name, section, venue, subject..." onInput={() => window.renderCoverageHistory?.()} />
                                                        </div>
                                                    </div>

                                                    <div id="covHistYearSummaryStrip" className="d-flex flex-wrap align-items-center justify-content-between gap-2 p-2 px-3 rounded border border-secondary bg-dark mb-3">
                                                        <div className="d-flex flex-wrap align-items-center gap-2">
                                                            <span className="small fw-semibold text-warning me-1">
                                                                <i className="fa-solid fa-graduation-cap me-1"></i>Periods Covered by Year:
                                                            </span>
                                                            <div id="covHistYearBadgesContainer" className="d-flex flex-wrap gap-2"></div>
                                                        </div>
                                                        <button type="button" id="covHistToggleClassBreakdownBtn" className="btn btn-xs btn-outline-primary py-1 px-2 fw-semibold" onClick={() => window.toggleCoverageHistoryClassSummary?.()}>
                                                            <i className="fa-solid fa-layer-group me-1"></i> Year / Dept / Section Breakdown
                                                        </button>
                                                    </div>

                                                    <div id="coverageHistoryFacultySummary" className="mb-4">
                                                        <h6 id="covHistSummaryHeading" className="fw-bold text-warning mb-2"><i className="fa-solid fa-chart-simple me-1"></i> Total Periods Covered by Faculty (Own TT + Substitutions)</h6>
                                                        <div className="table-responsive" style={{ maxHeight: '240px', overflowY: 'auto' }}>
                                                            <table id="coverageHistorySummaryTable" className="table table-dark table-striped table-hover table-sm align-middle small mb-0">
                                                                <thead className="table-secondary sticky-top">
                                                                    <tr>
                                                                        <th>Faculty ID</th>
                                                                        <th>Faculty Name &amp; Handling Subjects</th>
                                                                        <th>Classes / Year / Sem</th>
                                                                        <th>Department</th>
                                                                        <th className="text-center">Own Periods</th>
                                                                        <th className="text-center">Sub Covered</th>
                                                                        <th className="text-center">Total Covered</th>
                                                                        <th className="text-center">Absent (Sub'd)</th>
                                                                        {isAdmin && <th className="text-center">Action</th>}
                                                                    </tr>
                                                                </thead>
                                                                <tbody id="coverageHistorySummaryBody">
                                                                    <tr><td colSpan={isAdmin ? 9 : 8} className="text-center text-muted py-3">Loading summary...</td></tr>
                                                                </tbody>
                                                            </table>
                                                        </div>
                                                    </div>

                                                    <div id="coverageHistoryClassSummary" className="mb-4 d-none">
                                                        <h6 className="fw-bold text-warning mb-2"><i className="fa-solid fa-chart-column me-1"></i> Periods Covered by Year / Semester / Department / Section / Subject</h6>
                                                        <div className="table-responsive" style={{ maxHeight: '240px', overflowY: 'auto' }}>
                                                            <table id="coverageHistoryClassSummaryTable" className="table table-dark table-striped table-hover table-sm align-middle small mb-0">
                                                                <thead className="table-secondary sticky-top">
                                                                    <tr>
                                                                        <th>Faculty</th>
                                                                        <th>Year / Class &amp; Sem</th>
                                                                        <th>Department</th>
                                                                        <th>Section</th>
                                                                        <th>Subjects Covered</th>
                                                                        <th className="text-center">Own</th>
                                                                        <th className="text-center">Sub</th>
                                                                        <th className="text-center">Total Periods Covered</th>
                                                                    </tr>
                                                                </thead>
                                                                <tbody id="coverageHistoryClassSummaryBody">
                                                                    <tr><td colSpan="8" className="text-center text-muted py-3">Select a Year, Class, or breakdown toggle to view periods covered by Year / Dept / Section.</td></tr>
                                                                </tbody>
                                                            </table>
                                                        </div>
                                                    </div>

                                                    <div>
                                                        <div className="d-flex justify-content-between align-items-center mb-2">
                                                            <h6 id="covHistDetailHeading" className="fw-bold text-info mb-0"><i className="fa-solid fa-list-check me-1"></i> Detailed Substitution &amp; Coverage History</h6>
                                                            <span id="covHistDetailCountBadge" className="badge bg-info text-dark">0 records</span>
                                                        </div>
                                                        <div className="table-responsive" style={{ maxHeight: '320px', overflowY: 'auto' }}>
                                                            <table id="coverageHistoryDetailTable" className="table table-dark table-striped table-hover table-sm align-middle small mb-0">
                                                                <thead className="table-secondary sticky-top">
                                                                    <tr>
                                                                        <th>Date</th>
                                                                        <th>Period &amp; Timings</th>
                                                                        <th>Class / Department / Section</th>
                                                                        <th>Venue</th>
                                                                        <th>Subject</th>
                                                                        <th>Absent / Assigning Faculty</th>
                                                                        <th>Handled By (Substitute)</th>
                                                                        <th>Reason / Role</th>
                                                                    </tr>
                                                                </thead>
                                                                <tbody id="coverageHistoryDetailBody">
                                                                    <tr><td colSpan="8" className="text-center text-muted py-3">Loading substitution history...</td></tr>
                                                                </tbody>
                                                            </table>
                                                        </div>
                                                    </div>
                                                </div>
                                                <div className="modal-footer border-secondary">
                                                    <button type="button" className="btn btn-secondary btn-sm" data-bs-dismiss="modal">Close</button>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                )}

                                {/* Academic Calendar Modal (Admin uploads/updates PDF or Image; Faculty & Students view) */}
                                <div className="modal fade" id="academicCalendarModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary d-flex flex-wrap justify-content-between align-items-center gap-2">
                                                <div>
                                                    <h5 className="modal-title text-info fw-bold mb-0">
                                                        <i className="fa-solid fa-calendar-days me-2 text-warning"></i>
                                                        Academic Calendar
                                                    </h5>
                                                    <small className="text-muted">
                                                        {isAdmin
                                                            ? 'Upload or update the semester Academic Calendar (PDF or Image) & holidays. Period coverage history counts use active semester working days only.'
                                                            : 'Official Semester Academic Calendar uploaded by Admin (Holidays & Working Days schedule).'}
                                                    </small>
                                                </div>
                                                <div className="d-flex align-items-center gap-2">
                                                    <a id="academicCalendarDownloadLink" href="#download-calendar" target="_blank" rel="noreferrer" className="btn btn-sm btn-outline-info d-none">
                                                        <i className="fa-solid fa-download me-1"></i> Open / Download File
                                                    </a>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                {isAdmin && (
                                                    <div id="adminAcademicCalendarUploadPanel" className="card bg-dark border-info mb-3">
                                                        <div className="card-header border-info py-2 d-flex justify-content-between align-items-center flex-wrap gap-2">
                                                            <span className="fw-bold text-info small">
                                                                <i className="fa-solid fa-file-arrow-up me-2"></i>Upload / Update Semester Academic Calendar (Admin Only)
                                                            </span>
                                                            <span className="badge bg-warning text-dark">Sem-to-Sem Update Syncs Coverage History</span>
                                                        </div>
                                                        <div className="card-body">
                                                            <form id="academicCalendarUploadForm" onSubmit={(e) => window.handleAcademicCalendarUpload?.(e)}>
                                                                <div className="row g-2 mb-2">
                                                                    <div className="col-md-4">
                                                                        <label className="form-label small text-muted mb-1">Calendar Title</label>
                                                                        <input id="acadCalTitleInput" type="text" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. 2026-2027 EVEN Semester" />
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">Academic Year</label>
                                                                        <input id="acadCalYearInput" type="text" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="2026-2027" />
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">Semester</label>
                                                                        <select id="acadCalSemSelect" className="form-select form-select-sm bg-dark text-white border-secondary" defaultValue="EVEN">
                                                                            <option value="ODD">ODD</option>
                                                                            <option value="EVEN">EVEN</option>
                                                                        </select>
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">Start Date</label>
                                                                        <input id="acadCalStartDateInput" type="date" className="form-control form-control-sm bg-dark text-white border-secondary" />
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">End Date</label>
                                                                        <input id="acadCalEndDateInput" type="date" className="form-control form-control-sm bg-dark text-white border-secondary" />
                                                                    </div>
                                                                </div>
                                                                <div className="row g-2 mb-2 align-items-end">
                                                                    <div className="col-md-5">
                                                                        <label className="form-label small text-warning mb-1">Calendar File (PDF or Image: .pdf, .png, .jpg, .webp)</label>
                                                                        <input id="acadCalFileInput" type="file" accept=".pdf,image/*" className="form-control form-control-sm bg-dark text-white border-secondary" />
                                                                    </div>
                                                                    <div className="col-md-5">
                                                                        <div id="acadCalDefaultRuleBanner" className="p-2 rounded border border-info bg-dark text-white small d-flex align-items-center gap-2">
                                                                            <i className="fa-solid fa-calendar-check text-info"></i>
                                                                            <div>
                                                                                <strong className="text-info">Default Plan:</strong> According to Academic Calendar{' '}
                                                                                <span className="text-muted">(Sundays, 1st &amp; 3rd Saturdays &amp; Festival Holidays auto-excluded)</span>
                                                                            </div>
                                                                        </div>
                                                                    </div>
                                                                    <div className="col-md-2 text-end">
                                                                        <button type="submit" id="acadCalUploadSubmitBtn" className="btn btn-sm btn-info fw-bold w-100 text-dark">
                                                                            <i className="fa-solid fa-cloud-arrow-up me-1"></i> Upload &amp; Activate
                                                                        </button>
                                                                    </div>
                                                                </div>
                                                                <div id="academicCalendarUploadStatus" className="alert alert-danger py-2 mt-2 mb-0 small d-none" role="alert" aria-live="polite"></div>
                                                            </form>

                                                            <div className="mt-3 pt-2 border-top border-secondary">
                                                                <div className="small fw-semibold text-warning mb-2">
                                                                    <i className="fa-solid fa-umbrella-beach me-1"></i> Festival / Pooja Holidays &amp; Working Saturday Overrides (Excluded/Included in Coverage History)
                                                                </div>
                                                                <div className="row g-2 align-items-end mb-2">
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">From Date</label>
                                                                        <input id="acadCalHolidayFromInput" type="date" className="form-control form-control-sm bg-dark text-white border-secondary" />
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">To Date</label>
                                                                        <input id="acadCalHolidayToInput" type="date" className="form-control form-control-sm bg-dark text-white border-secondary" />
                                                                    </div>
                                                                    <div className="col-md-4">
                                                                        <label className="form-label small text-muted mb-1">Holiday / Event Name</label>
                                                                        <input id="acadCalHolidayLabelInput" type="text" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. Pooja Holiday / Pongal / Republic Day" />
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">Day Type</label>
                                                                        <select id="acadCalHolidayTypeSelect" className="form-select form-select-sm bg-dark text-white border-secondary" defaultValue="HOLIDAY">
                                                                            <option value="HOLIDAY">Holiday (Exclude)</option>
                                                                            <option value="WORKING">Compensated Working Day (Include)</option>
                                                                        </select>
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <button type="button" id="acadCalAddHolidayBtn" className="btn btn-sm btn-outline-warning w-100 fw-semibold" onClick={() => window.addAcademicCalendarHolidayEntry?.()}>
                                                                            <i className="fa-solid fa-plus me-1"></i> Add Entry
                                                                        </button>
                                                                    </div>
                                                                </div>
                                                                <div id="acadCalPendingHolidaysList" className="small"></div>
                                                                <div id="acadCalUpdateExistingRow" className="mt-2 text-end d-none">
                                                                    <button type="button" id="acadCalSaveChangesBtn" className="btn btn-sm btn-success fw-semibold" onClick={() => window.saveActiveAcademicCalendarChanges?.()}>
                                                                        <i className="fa-solid fa-floppy-disk me-1"></i> Save Rules &amp; Holidays to Active Calendar
                                                                    </button>
                                                                </div>
                                                            </div>
                                                        </div>
                                                    </div>
                                                )}

                                                <div id="academicCalendarMetaSummary" className="mb-3"></div>
                                                <div id="academicCalendarViewerContainer" className="mb-3"></div>
                                                <div id="academicCalendarHolidaysSection" className="mb-3"></div>
                                                {isAdmin && <div id="academicCalendarHistorySection"></div>}
                                            </div>
                                            <div className="modal-footer border-secondary">
                                                <button type="button" className="btn btn-secondary btn-sm" data-bs-dismiss="modal">Close</button>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                {isAdmin && (
                                    <div className="modal fade" id="adminLeaveApprovalModal" tabIndex="-1">
                                        <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                            <div className="modal-content bg-dark text-white border-secondary">
                                                <div className="modal-header border-secondary d-flex flex-wrap justify-content-between align-items-center gap-2">
                                                    <div>
                                                        <h5 className="modal-title text-success fw-bold mb-0">
                                                            <i className="fa-solid fa-clipboard-check me-2"></i> Approve Faculty Leaves &amp; Substitutions
                                                        </h5>
                                                        <small className="text-muted">Review faculty leave applications &amp; arranged substitutions. Only approved leaves reflect in the faculty&apos;s Leave / Sub Form download.</small>
                                                    </div>
                                                    <div className="d-flex align-items-center gap-2">
                                                        <span id="adminApprovalPendingCountBadge" className="badge bg-warning text-dark">0 Pending</span>
                                                        <button type="button" className="btn btn-sm btn-outline-light" onClick={() => window.openAdminLeaveApprovalModal?.({ keepOpen: true })} title="Refresh">
                                                            <i className="fa-solid fa-rotate"></i>
                                                        </button>
                                                        <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                    </div>
                                                </div>
                                                <div className="modal-body">
                                                    <div className="row g-2 mb-3 align-items-end">
                                                        <div className="col-md-4">
                                                            <label className="form-label small text-muted mb-1">Approval Status</label>
                                                            <select id="adminLeaveApprovalStatusFilter" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.renderAdminLeaveApprovalList?.()}>
                                                                <option value="PENDING">Pending Approval Only</option>
                                                                <option value="APPROVED">Approved Leaves</option>
                                                                <option value="REJECTED">Declined Leaves</option>
                                                                <option value="ALL">All Requests</option>
                                                            </select>
                                                        </div>
                                                        <div className="col-md-5">
                                                            <label className="form-label small text-muted mb-1">Search Faculty / Date / Reason</label>
                                                            <input type="text" id="adminLeaveApprovalSearchInput" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Search faculty name, ID, date, subject..." onInput={() => window.renderAdminLeaveApprovalList?.()} />
                                                        </div>
                                                        <div className="col-md-3 text-end">
                                                            <label className="form-label small text-muted mb-1">Admin Remarks (Optional)</label>
                                                            <input type="text" id="adminLeaveApprovalRemarksInput" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. Approved as requested" />
                                                        </div>
                                                    </div>
                                                    <div className="table-responsive" style={{ maxHeight: '420px', overflowY: 'auto' }}>
                                                        <table id="adminLeaveApprovalTable" className="table table-dark table-striped table-hover table-sm align-middle small mb-0">
                                                            <thead className="table-secondary sticky-top">
                                                                <tr>
                                                                    <th>Faculty Name &amp; ID</th>
                                                                    <th>Dept</th>
                                                                    <th>Leave Date(s)</th>
                                                                    <th>Reason</th>
                                                                    <th>Period / Substitution Details</th>
                                                                    <th>Status</th>
                                                                    <th className="text-center">Action</th>
                                                                </tr>
                                                            </thead>
                                                            <tbody id="adminLeaveApprovalBody">
                                                                <tr><td colSpan="7" className="text-center text-muted py-4">Loading faculty leave &amp; substitution requests...</td></tr>
                                                            </tbody>
                                                        </table>
                                                    </div>
                                                </div>
                                                <div className="modal-footer border-secondary">
                                                    <button type="button" className="btn btn-secondary btn-sm" data-bs-dismiss="modal">Close</button>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                )}

                                {/* Academic Calendar Modal (Admin uploads/updates PDF or Image; Faculty & Students view) */}
                                <div className="modal fade" id="academicCalendarModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary d-flex flex-wrap justify-content-between align-items-center gap-2">
                                                <div>
                                                    <h5 className="modal-title text-info fw-bold mb-0">
                                                        <i className="fa-solid fa-calendar-days me-2 text-warning"></i>
                                                        Academic Calendar
                                                    </h5>
                                                    <small className="text-muted">
                                                        {isAdmin
                                                            ? 'Upload or update the semester Academic Calendar (PDF or Image) & holidays. Period coverage history counts use active semester working days only.'
                                                            : 'Official Semester Academic Calendar uploaded by Admin (Holidays & Working Days schedule).'}
                                                    </small>
                                                </div>
                                                <div className="d-flex align-items-center gap-2">
                                                    <a id="academicCalendarDownloadLink" href="#download-calendar" target="_blank" rel="noreferrer" className="btn btn-sm btn-outline-info d-none">
                                                        <i className="fa-solid fa-download me-1"></i> Open / Download File
                                                    </a>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                {isAdmin && (
                                                    <div id="adminAcademicCalendarUploadPanel" className="card bg-dark border-info mb-3">
                                                        <div className="card-header border-info py-2 d-flex justify-content-between align-items-center flex-wrap gap-2">
                                                            <span className="fw-bold text-info small">
                                                                <i className="fa-solid fa-file-arrow-up me-2"></i>Upload / Update Semester Academic Calendar (Admin Only)
                                                            </span>
                                                            <span className="badge bg-warning text-dark">Sem-to-Sem Update Syncs Coverage History</span>
                                                        </div>
                                                        <div className="card-body">
                                                            <form id="academicCalendarUploadForm" onSubmit={(e) => window.handleAcademicCalendarUpload?.(e)}>
                                                                <div className="row g-2 mb-2">
                                                                    <div className="col-md-4">
                                                                        <label className="form-label small text-muted mb-1">Calendar Title</label>
                                                                        <input id="acadCalTitleInput" type="text" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. 2026-2027 EVEN Semester" />
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">Academic Year</label>
                                                                        <input id="acadCalYearInput" type="text" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="2026-2027" />
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">Semester</label>
                                                                        <select id="acadCalSemSelect" className="form-select form-select-sm bg-dark text-white border-secondary" defaultValue="EVEN">
                                                                            <option value="ODD">ODD</option>
                                                                            <option value="EVEN">EVEN</option>
                                                                        </select>
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">Start Date</label>
                                                                        <input id="acadCalStartDateInput" type="date" className="form-control form-control-sm bg-dark text-white border-secondary" />
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">End Date</label>
                                                                        <input id="acadCalEndDateInput" type="date" className="form-control form-control-sm bg-dark text-white border-secondary" />
                                                                    </div>
                                                                </div>
                                                                <div className="row g-2 mb-2 align-items-end">
                                                                    <div className="col-md-5">
                                                                        <label className="form-label small text-warning mb-1">Calendar File (PDF or Image: .pdf, .png, .jpg, .webp)</label>
                                                                        <input id="acadCalFileInput" type="file" accept=".pdf,image/*" className="form-control form-control-sm bg-dark text-white border-secondary" />
                                                                    </div>
                                                                    <div className="col-md-5">
                                                                        <div id="acadCalDefaultRuleBanner" className="p-2 rounded border border-info bg-dark text-white small d-flex align-items-center gap-2">
                                                                            <i className="fa-solid fa-calendar-check text-info"></i>
                                                                            <div>
                                                                                <strong className="text-info">Default Plan:</strong> According to Academic Calendar{' '}
                                                                                <span className="text-muted">(Sundays, 1st &amp; 3rd Saturdays &amp; Festival Holidays auto-excluded)</span>
                                                                            </div>
                                                                        </div>
                                                                    </div>
                                                                    <div className="col-md-2 text-end">
                                                                        <button type="submit" id="acadCalUploadSubmitBtn" className="btn btn-sm btn-info fw-bold w-100 text-dark">
                                                                            <i className="fa-solid fa-cloud-arrow-up me-1"></i> Upload &amp; Activate
                                                                        </button>
                                                                    </div>
                                                                </div>
                                                            </form>

                                                            <div className="mt-3 pt-2 border-top border-secondary">
                                                                <div className="small fw-semibold text-warning mb-2">
                                                                    <i className="fa-solid fa-umbrella-beach me-1"></i> Festival / Pooja Holidays &amp; Working Saturday Overrides (Excluded/Included in Coverage History)
                                                                </div>
                                                                <div className="row g-2 align-items-end mb-2">
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">From Date</label>
                                                                        <input id="acadCalHolidayFromInput" type="date" className="form-control form-control-sm bg-dark text-white border-secondary" />
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">To Date</label>
                                                                        <input id="acadCalHolidayToInput" type="date" className="form-control form-control-sm bg-dark text-white border-secondary" />
                                                                    </div>
                                                                    <div className="col-md-4">
                                                                        <label className="form-label small text-muted mb-1">Holiday / Event Name</label>
                                                                        <input id="acadCalHolidayLabelInput" type="text" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. Pooja Holiday / Pongal / Republic Day" />
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <label className="form-label small text-muted mb-1">Day Type</label>
                                                                        <select id="acadCalHolidayTypeSelect" className="form-select form-select-sm bg-dark text-white border-secondary" defaultValue="HOLIDAY">
                                                                            <option value="HOLIDAY">Holiday (Exclude)</option>
                                                                            <option value="WORKING">Compensated Working Day (Include)</option>
                                                                        </select>
                                                                    </div>
                                                                    <div className="col-md-2">
                                                                        <button type="button" id="acadCalAddHolidayBtn" className="btn btn-sm btn-outline-warning w-100 fw-semibold" onClick={() => window.addAcademicCalendarHolidayEntry?.()}>
                                                                            <i className="fa-solid fa-plus me-1"></i> Add Entry
                                                                        </button>
                                                                    </div>
                                                                </div>
                                                                <div id="acadCalPendingHolidaysList" className="small"></div>
                                                                <div id="acadCalUpdateExistingRow" className="mt-2 text-end d-none">
                                                                    <button type="button" id="acadCalSaveChangesBtn" className="btn btn-sm btn-success fw-semibold" onClick={() => window.saveActiveAcademicCalendarChanges?.()}>
                                                                        <i className="fa-solid fa-floppy-disk me-1"></i> Save Rules &amp; Holidays to Active Calendar
                                                                    </button>
                                                                </div>
                                                            </div>
                                                        </div>
                                                    </div>
                                                )}

                                                <div id="academicCalendarMetaSummary" className="mb-3"></div>
                                                <div id="academicCalendarViewerContainer" className="mb-3"></div>
                                                <div id="academicCalendarHolidaysSection" className="mb-3"></div>
                                                {isAdmin && <div id="academicCalendarHistorySection"></div>}
                                            </div>
                                            <div className="modal-footer border-secondary">
                                                <button type="button" className="btn btn-secondary btn-sm" data-bs-dismiss="modal">Close</button>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="adminAbsentNotifModal" tabIndex="-1">
                                    <div className="modal-dialog modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-info fw-bold"><i className="fa-solid fa-bell me-2"></i> Faculty Leave &amp; Substitution Alerts</h5>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body">
                                                <div id="adminAbsentNotifList"></div>
                                            </div>
                                            <div className="modal-footer border-secondary">
                                                <button type="button" className="btn btn-secondary" data-bs-dismiss="modal">Close</button>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="toast-container">
                                    <div id="seceToast" className="toast sece-toast" role="alert">
                                        <div className="toast-header bg-transparent  border-0">
                                            <i id="toastIcon" className="fa-solid fa-circle-check text-success me-2"></i>
                                            <strong className="me-auto" id="toastTitle">Notification Sent</strong>
                                            <small className="text-muted" id="toastTime">Just now</small>
                                            <button type="button" className="btn-close btn-close-white" data-bs-dismiss="toast"></button>
                                        </div>
                                        <div className="toast-body small" id="toastBody">
                                            Message delivered successfully to registered Email & Phone numbers.
                                        </div>
                                    </div>
                                </div>





                                <div className="modal fade" id="studentDetailsOnlyModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-info fw-bold"><i className="fa-solid fa-clipboard-list me-2"></i>View Students Details</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <div className="alert alert-info py-2 small">This view is access to Admin and Class Advisor only. It contains sensitive student login details.</div>

                                                <div className="d-flex justify-content-end mb-3">
                                                    <div className="input-group" style={{ maxWidth: '300px' }}>
                                                        <input type="text" id="studentSearchInput" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Enter Register No" />
                                                        <button className="btn btn-sm btn-outline-info" type="button" onClick={() => {
                                                            const q = document.getElementById('studentSearchInput').value;
                                                            window.openStudentDetailsModal(q);
                                                        }}><i className="fa-solid fa-search"></i> Search</button>
                                                    </div>
                                                </div>

                                                <div className="table-responsive">
                                                    <table className="table table-dark table-striped table-hover align-middle small">
                                                        <thead><tr><th>Register Number</th><th>Roll Number</th><th>Name</th><th>Class / Section</th><th>Personal Email</th><th>College Mail ID</th><th>Mobile</th><th>Parent Mobile 1</th><th>Parent Mobile 2</th><th>Username</th><th>Password</th><th>Action</th></tr></thead>
                                                        <tbody id="studentDetailsOnlyBody"></tbody>
                                                    </table>
                                                </div>
                                            </div>
                                            <div className="modal-footer border-secondary">
                                                <button type="button" className="btn btn-secondary" data-bs-dismiss="modal">Close</button>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                {/* Edit Student Modal */}
                                <div className="modal fade" id="editStudentModal" tabIndex="-1" style={{ zIndex: 1060 }}>
                                    <div className="modal-dialog modal-lg modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary d-flex justify-content-between align-items-center">
                                                <h5 className="modal-title text-warning fw-bold mb-0"><i className="fa-solid fa-user-pen me-2"></i> Edit Student</h5>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body">
                                                <div id="editStudentAlert" className="alert d-none small py-2"></div>
                                                <form id="editStudentForm" noValidate onSubmit={(e) => { e.preventDefault(); try { window.submitEditStudentForm(e); } catch (err) { alert("Error submitting form: " + err.message); } }}>
                                                    <input type="hidden" id="esId" />
                                                    <div className="row g-2 mb-2">
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Name <span className="text-danger">*</span></label>
                                                            <input type="text" id="esFirstName" className="form-control form-control-sm bg-dark text-white" required placeholder="e.g. Renius K" />
                                                        </div>
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Roll Number <span className="text-danger">*</span></label>
                                                            <input type="text" id="esLastName" className="form-control form-control-sm bg-dark text-white" required placeholder="e.g. 24CS001" />
                                                        </div>
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Register No <span className="text-danger">*</span></label>
                                                            <input
                                                                type="text"
                                                                id="esRegNo"
                                                                inputMode="numeric"
                                                                minLength={12}
                                                                maxLength={12}
                                                                pattern="\d{12}"
                                                                title="Register Number must be a 12-digit integer number"
                                                                onInput={(e) => { e.target.value = e.target.value.replace(/\D/g, '').slice(0, 12); }}
                                                                placeholder="e.g. 718124230001"
                                                                className="form-control form-control-sm bg-dark text-white"
                                                                required
                                                            />
                                                        </div>
                                                    </div>
                                                    <div className="row g-2 mb-2">
                                                        <div className="col-md-6">
                                                            <label className="form-label small">Personal Email</label>
                                                            <input type="email" id="esEmail" className="form-control form-control-sm bg-dark text-white" />
                                                        </div>
                                                        <div className="col-md-6">
                                                            <label className="form-label small">College Email <span className="text-danger">*</span></label>
                                                            <input type="email" id="esCollegeEmail" className="form-control form-control-sm bg-dark text-white" required />
                                                        </div>
                                                    </div>
                                                    <div className="row g-2 mb-2">
                                                        <div className="col-md-3">
                                                            <label className="form-label small">Student Phone</label>
                                                            <input type="tel" id="esPhone" className="form-control form-control-sm bg-dark text-white" />
                                                        </div>
                                                        <div className="col-md-3">
                                                            <label className="form-label small">Parent Phone 1 <span className="text-danger">*</span></label>
                                                            <input type="tel" id="esParentPhone1" className="form-control form-control-sm bg-dark text-white" required />
                                                        </div>
                                                        <div className="col-md-3">
                                                            <label className="form-label small">Parent Phone 2</label>
                                                            <input type="tel" id="esParentPhone2" className="form-control form-control-sm bg-dark text-white" />
                                                        </div>
                                                        <div className="col-md-3">
                                                            <label className="form-label small">Resident Type <span className="text-danger">*</span></label>
                                                            <select id="esResidentType" className="form-select form-select-sm bg-dark text-white border-secondary" required onChange={(e) => {
                                                                const el = document.getElementById('esHostelFields');
                                                                if (el) el.classList.toggle('d-none', e.target.value !== 'Hosteller');
                                                            }}>
                                                                <option value="">Select...</option>
                                                                <option value="Hosteller">Hosteller</option>
                                                                <option value="Day Scholar">Day Scholar</option>
                                                            </select>
                                                        </div>
                                                    </div>
                                                    <div id="esHostelFields" className="row g-2 mb-2 d-none">
                                                        <div className="col-md-6">
                                                            <label className="form-label small">Hostel Block</label>
                                                            <input type="text" id="esHostelBlock" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. A Block" />
                                                        </div>
                                                        <div className="col-md-6">
                                                            <label className="form-label small">Room Number</label>
                                                            <input type="text" id="esRoomNumber" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. 204" />
                                                        </div>
                                                    </div>
                                                    <div className="row g-2 mb-3">
                                                        <div className="col-md-3">
                                                            <label className="form-label small">Department <span className="text-danger">*</span></label>
                                                            <input type="text" id="esDept" list="deptDatalist" className="form-control form-control-sm bg-dark text-white border-secondary" required autoComplete="off" />
                                                        </div>
                                                        <div className="col-md-3">
                                                            <label className="form-label small">Course <span className="text-danger">*</span></label>
                                                            <input type="text" id="esCourse" list="courseDatalist" className="form-control form-control-sm bg-dark text-white border-secondary" required autoComplete="off" />
                                                        </div>
                                                        <div className="col-md-3">
                                                            <label className="form-label small">Section <span className="text-danger">*</span></label>
                                                            <input type="text" id="esSection" list="sectionDatalist" className="form-control form-control-sm bg-dark text-white border-secondary" required autoComplete="off" />
                                                        </div>
                                                        <div className="col-md-3">
                                                            <label className="form-label small">Semester <span className="text-danger">*</span></label>
                                                            <input type="number" id="esSemester" className="form-control form-control-sm bg-dark text-white" required min="1" max="8" />
                                                        </div>
                                                    </div>
                                                    <button type="submit" className="btn btn-warning w-100 fw-bold"><i className="fa-solid fa-save me-1"></i> Update Student</button>
                                                </form>
                                            </div>
                                        </div>
                                    </div>
                                </div>
                                {/* Manage Students Modal */}
                                <div className="modal fade" id="manageStudentsModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary d-flex justify-content-between align-items-center">
                                                <h5 className="modal-title text-info fw-bold mb-0"><i className="fa-solid fa-users me-2"></i> Manage Students</h5>
                                                <div className="d-flex align-items-center gap-2">
                                                    <button type="button" className="btn btn-sm btn-outline-info" onClick={() => window.downloadStudentExcel && window.downloadStudentExcel()} style={{ whiteSpace: 'nowrap' }}>
                                                        <i className="fa-solid fa-file-arrow-down me-1"></i> Download Excel
                                                    </button>
                                                    <input type="file" id="importAdminStudentExcelInput" accept=".xlsx, .xls, .csv" style={{ display: "none" }} onChange={(e) => window.importStudentExcel && window.importStudentExcel(e, true)} />
                                                    <button type="button" className="btn btn-sm btn-outline-success" onClick={() => document.getElementById('importAdminStudentExcelInput').click()} style={{ whiteSpace: 'nowrap' }}>
                                                        <i className="fa-solid fa-file-excel me-1"></i> Import Excel
                                                    </button>
                                                    <button type="button" className="btn-close btn-close-white ms-2" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <div id="manageStudentsAlert" className="alert d-none small py-2"></div>
                                                <form id="manageStudentsForm" onSubmit={(e) => { e.preventDefault(); try { window.submitManageStudentForm(e); } catch (err) { alert("Error submitting form: " + err.message); } }}>
                                                    <div className="row g-2 mb-2">
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Name <span className="text-danger">*</span></label>
                                                            <input type="text" id="msFirstName" className="form-control form-control-sm bg-dark text-white" required placeholder="e.g. Renius K" />
                                                        </div>
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Roll Number <span className="text-danger">*</span></label>
                                                            <input type="text" id="msLastName" className="form-control form-control-sm bg-dark text-white" required placeholder="e.g. 24CS001" />
                                                        </div>
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Register Number <span className="text-danger">*</span></label>
                                                            <input
                                                                type="text"
                                                                id="msRegNo"
                                                                inputMode="numeric"
                                                                minLength={12}
                                                                maxLength={12}
                                                                pattern="\d{12}"
                                                                title="Register Number must be a 12-digit integer number"
                                                                onInput={(e) => { e.target.value = e.target.value.replace(/\D/g, '').slice(0, 12); }}
                                                                className="form-control form-control-sm bg-dark text-white"
                                                                required
                                                                placeholder="e.g. 718124230001"
                                                            />
                                                        </div>
                                                    </div>
                                                    <div className="row g-2 mb-2">
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Personal Email <span className="text-danger">*</span></label>
                                                            <input type="email" id="msEmail" className="form-control form-control-sm bg-dark text-white" required />
                                                        </div>
                                                        <div className="col-md-4">
                                                            <label className="form-label small">College Email <span className="text-danger">*</span></label>
                                                            <input type="email" id="msCollegeEmail" className="form-control form-control-sm bg-dark text-white" required />
                                                        </div>
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Mobile Number <span className="text-danger">*</span></label>
                                                            <input type="tel" id="msPhone" className="form-control form-control-sm bg-dark text-white" required />
                                                        </div>
                                                    </div>
                                                    <div className="row g-2 mb-2">
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Parent 1 Mobile <span className="text-danger">*</span></label>
                                                            <input type="tel" id="msParentPhone1" className="form-control form-control-sm bg-dark text-white" required />
                                                        </div>
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Parent 2 Mobile <span className="text-muted">(Optional)</span></label>
                                                            <input type="tel" id="msParentPhone2" className="form-control form-control-sm bg-dark text-white" />
                                                        </div>
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Resident Type <span className="text-danger">*</span></label>
                                                            <select id="msResidentType" className="form-select form-select-sm bg-dark text-white border-secondary" required>
                                                                <option value="">Select...</option>
                                                                <option value="Hosteller">Hosteller</option>
                                                                <option value="Day Scholar">Day Scholar</option>
                                                            </select>
                                                        </div>
                                                    </div>
                                                    <div className="row g-2 mb-3">
                                                        <div className="col-md-3">
                                                            <label className="form-label small">Department <span className="text-danger">*</span></label>
                                                            <input type="text" id="msDept" list="deptDatalist" className="form-control form-control-sm bg-dark text-white border-secondary" required placeholder="e.g. CSE" autoComplete="off" />
                                                            <datalist id="deptDatalist"></datalist>
                                                        </div>
                                                        <div className="col-md-3">
                                                            <label className="form-label small">Class <span className="text-danger">*</span></label>
                                                            <input type="text" id="msCourse" list="courseDatalist" className="form-control form-control-sm bg-dark text-white border-secondary" required placeholder="e.g. BTECH-CSE" autoComplete="off" />
                                                            <datalist id="courseDatalist"></datalist>
                                                        </div>
                                                        <div className="col-md-3">
                                                            <label className="form-label small">Section <span className="text-danger">*</span></label>
                                                            <input type="text" id="msSection" list="sectionDatalist" className="form-control form-control-sm bg-dark text-white border-secondary" required placeholder="e.g. II CSE C" autoComplete="off" />
                                                            <datalist id="sectionDatalist"></datalist>
                                                        </div>
                                                        <div className="col-md-3">
                                                            <label className="form-label small">Semester <span className="text-danger">*</span></label>
                                                            <input type="number" id="msSemester" className="form-control form-control-sm bg-dark text-white" required min="1" max="8" defaultValue="3" />
                                                        </div>
                                                    </div>
                                                    <button type="submit" className="btn btn-sm btn-primary w-100"><i className="fa-solid fa-plus me-1"></i> Add Student</button>
                                                </form>
                                                <hr className="border-secondary" />
                                                <p className="small text-info fw-bold mb-2"><i className="fa-solid fa-list me-1"></i> Recently Added Students</p>
                                                <div className="table-responsive" style={{ maxHeight: '260px', overflowY: 'auto' }}>
                                                    <table className="table table-dark table-sm table-hover align-middle small text-nowrap mb-0">
                                                        <thead className="table-secondary sticky-top">
                                                            <tr>
                                                                <th>#</th>
                                                                <th>Register Number</th>
                                                                <th>Roll Number</th>
                                                                <th>Name</th>
                                                                <th>Personal Email</th>
                                                                <th>College Email</th>
                                                                <th>Mobile</th>
                                                                <th>Parent 1</th>
                                                                <th>Parent 2</th>
                                                                <th>Department</th>
                                                                <th>Class</th>
                                                                <th>Section</th>
                                                                <th>Sem</th>
                                                                <th>Resident</th>
                                                                <th className="text-center" style={{ position: 'sticky', right: 0, zIndex: 3, backgroundColor: '#41464b' }}>Action</th>
                                                            </tr>
                                                        </thead>
                                                        <tbody id="manageStudentsList">
                                                            <tr><td colSpan="15" className="text-center text-muted">No students added yet.</td></tr>
                                                        </tbody>
                                                    </table>
                                                </div>
                                            </div>
                                            <div className="modal-footer border-secondary">
                                                <button type="button" className="btn btn-secondary" data-bs-dismiss="modal">Close</button>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                {/* Manage Class Advisors & Tutors Modal */}
                                <div className="modal fade" id="manageClassAdvisorsModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-warning fw-bold"><i className="fa-solid fa-user-tie me-2"></i> Manage Class Advisors &amp; Tutors</h5>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body">
                                                <div id="manageAdvisorAlert" className="alert d-none small py-2 mb-3"></div>
                                                <form id="assignClassAdvisorForm" onSubmit={(e) => { e.preventDefault(); window.assignClassAdvisor(); }} className="row g-2 mb-4 align-items-end">
                                                    <div className="col-md-3">
                                                        <label className="form-label small">Select Class / Section <span className="text-danger">*</span></label>
                                                        <select id="advisorSelectClass" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.onClassMentorSelectChange?.('class')} required></select>
                                                    </div>
                                                    <div className="col-md-3">
                                                        <label className="form-label small">Class Advisor (1 Only) <span className="text-danger">*</span></label>
                                                        <select id="advisorSelectFaculty" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.onClassMentorSelectChange?.('advisor')} required></select>
                                                    </div>
                                                    <div className="col-md-2">
                                                        <label className="form-label small">Tutor 1 (Optional)</label>
                                                        <select id="advisorSelectTutor1" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.onClassMentorSelectChange?.('tutor1')}></select>
                                                    </div>
                                                    <div className="col-md-2">
                                                        <label className="form-label small">Tutor 2 (Optional)</label>
                                                        <select id="advisorSelectTutor2" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.onClassMentorSelectChange?.('tutor2')}></select>
                                                    </div>
                                                    <div className="col-md-2 d-flex align-items-end">
                                                        <button type="submit" id="assignClassAdvisorBtn" className="btn btn-sm btn-success w-100 fw-semibold">Assign</button>
                                                    </div>
                                                </form>
                                                <div className="small text-muted mb-3">
                                                    <i className="fa-solid fa-circle-info me-1 text-info"></i>
                                                    Each class has <strong>1 Class Advisor</strong> and up to <strong>2 Tutors</strong> selected from the Faculty list. The same faculty member cannot be both Class Advisor and Tutor.
                                                </div>
                                                <hr className="border-secondary" />
                                                <h6 className="text-info mb-3">Current Class Advisors &amp; Tutors</h6>
                                                <div className="table-responsive">
                                                    <table className="table table-dark table-striped table-hover align-middle text-sm">
                                                        <thead>
                                                            <tr>
                                                                <th>Assigned Class</th>
                                                                <th>Class Advisor (1)</th>
                                                                <th>Tutor 1</th>
                                                                <th>Tutor 2</th>
                                                                <th className="text-center">Action</th>
                                                            </tr>
                                                        </thead>
                                                        <tbody id="classAdvisorsTbody"></tbody>
                                                    </table>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                {/* Admin View Full Faculty Details Modal */}
                                <div className="modal fade" id="adminViewFacultyModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-info fw-bold"><i className="fa-solid fa-address-card me-2"></i> Full Faculty Details</h5>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body">
                                                <div className="table-responsive">
                                                    <table className="table table-dark table-striped table-hover align-middle small text-nowrap">
                                                        <thead>
                                                            <tr>
                                                                <th>Faculty ID</th>
                                                                <th>Name</th>
                                                                <th>Designation</th>
                                                                <th>Department</th>
                                                                <th>Subject Handling</th>
                                                                <th>College Email</th>
                                                                <th>Mobile 1</th>
                                                                <th>Mobile 2</th>
                                                                <th>Action</th>
                                                            </tr>
                                                        </thead>
                                                        <tbody id="adminViewFacultyBody">
                                                            <tr><td colSpan="9" className="text-center text-muted">Loading faculty details...</td></tr>
                                                        </tbody>
                                                    </table>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                {/* Edit Faculty Modal */}
                                <div className="modal fade" id="editFacultyModal" tabIndex="-1">
                                    <div className="modal-dialog modal-lg modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-info fw-bold"><i className="fa-solid fa-user-pen me-2"></i> Edit Faculty</h5>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body">
                                                <input type="hidden" id="editFacultyId" />
                                                <div className="row g-3">
                                                    <div className="col-md-4">
                                                        <label className="form-label small">Name <span className="text-danger">*</span></label>
                                                        <input id="editFacultyFirstName" className="form-control bg-dark text-white border-secondary" placeholder="e.g. Dr. Arunprakash P" />
                                                    </div>
                                                    <div className="col-md-4">
                                                        <label className="form-label small">Designation</label>
                                                        <input id="editFacultyDesignation" list="facultyDesignationOptions" className="form-control bg-dark text-white border-secondary" placeholder="e.g. Assistant Professor" />
                                                    </div>
                                                    <div className="col-md-4">
                                                        <label className="form-label small">Faculty ID <span className="text-danger">*</span></label>
                                                        <input id="editFacultyEmpId" className="form-control bg-dark text-white border-secondary" placeholder="Faculty ID" />
                                                    </div>
                                                    <div className="col-md-6">
                                                        <label className="form-label small">College Email <span className="text-danger">*</span></label>
                                                        <input id="editFacultyCollegeEmail" type="email" className="form-control bg-dark text-white border-secondary" placeholder="College Email" />
                                                    </div>
                                                    <div className="col-md-6">
                                                        <label className="form-label small">Department</label>
                                                        <input id="editFacultyDept" className="form-control bg-dark text-white border-secondary" placeholder="Department" />
                                                    </div>
                                                    <div className="col-md-6">
                                                        <label className="form-label small">Mobile 1</label>
                                                        <input id="editFacultyPhone1" className="form-control bg-dark text-white border-secondary" placeholder="Mobile 1" />
                                                    </div>
                                                    <div className="col-md-6">
                                                        <label className="form-label small">Mobile 2</label>
                                                        <input id="editFacultyPhone2" className="form-control bg-dark text-white border-secondary" placeholder="Mobile 2" />
                                                    </div>
                                                    <div className="col-12">
                                                        <label className="form-label small">Subject Handling</label>
                                                        <input id="editFacultySubject" className="form-control bg-dark text-white border-secondary" placeholder="Subject Handling" />
                                                    </div>
                                                </div>
                                            </div>
                                            <div className="modal-footer border-secondary">
                                                <button type="button" className="btn btn-secondary" data-bs-dismiss="modal">Cancel</button>
                                                <button type="button" className="btn btn-info" onClick={() => window.saveEditFaculty && window.saveEditFaculty()}>
                                                    <i className="fa-solid fa-floppy-disk me-2"></i>Save Changes
                                                </button>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                {/* Manage Faculty Modal */}
                                <div className="modal fade" id="manageFacultyModal" tabIndex="-1">
                                    <div className="modal-dialog modal-lg modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary d-flex justify-content-between align-items-center">
                                                <h5 className="modal-title text-warning fw-bold mb-0"><i className="fa-solid fa-chalkboard-user me-2"></i> Add Faculty</h5>
                                                <div className="d-flex align-items-center gap-2">
                                                    <button type="button" className="btn btn-sm btn-outline-info" onClick={() => window.downloadFacultyExcel && window.downloadFacultyExcel()} style={{ whiteSpace: 'nowrap' }}>
                                                        <i className="fa-solid fa-file-arrow-down me-1"></i> Download Excel
                                                    </button>
                                                    <input type="file" id="importFacultyExcelInput" accept=".xlsx, .xls, .csv" style={{ display: "none" }} onChange={(e) => window.importFacultyExcel && window.importFacultyExcel(e)} />
                                                    <button type="button" className="btn btn-sm btn-outline-success" onClick={() => document.getElementById('importFacultyExcelInput').click()} style={{ whiteSpace: 'nowrap' }}>
                                                        <i className="fa-solid fa-file-excel me-1"></i> Import Excel
                                                    </button>
                                                    <button type="button" className="btn-close btn-close-white ms-2" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <p className="small text-muted mb-3">Add new faculty members. A backend User account will be automatically provisioned for them.</p>
                                                <div id="manageFacultyAlert" className="alert d-none small py-2"></div>
                                                <form id="manageFacultyForm" onSubmit={(e) => { e.preventDefault(); window.submitAddFacultyForm(e); }}>
                                                    <datalist id="facultyDesignationOptions">
                                                        <option value="Professor" />
                                                        <option value="Associate Professor" />
                                                        <option value="Assistant Professor" />
                                                        <option value="HoD" />
                                                        <option value="Lecturer" />
                                                        <option value="Lab Instructor" />
                                                    </datalist>
                                                    <div className="row g-2 mb-2">
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Name <span className="text-danger">*</span></label>
                                                            <input type="text" id="mfFirstName" className="form-control form-control-sm bg-dark text-white" required placeholder="e.g. Dr. Arunprakash P" />
                                                        </div>
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Designation <span className="text-danger">*</span></label>
                                                            <input type="text" id="mfDesignation" list="facultyDesignationOptions" className="form-control form-control-sm bg-dark text-white" required placeholder="e.g. Assistant Professor" />
                                                        </div>
                                                        <div className="col-md-4">
                                                            <label className="form-label small">Faculty ID <span className="text-danger">*</span></label>
                                                            <input type="text" id="mfLastName" className="form-control form-control-sm bg-dark text-white" required placeholder="e.g. fpa012345" />
                                                        </div>
                                                    </div>
                                                    <div className="row g-2 mb-2">
                                                        <div className="col-md-6">
                                                            <label className="form-label small">College Email <span className="text-danger">*</span></label>
                                                            <input type="email" id="mfCollegeEmail" className="form-control form-control-sm bg-dark text-white" required />
                                                        </div>
                                                        <div className="col-md-6">
                                                            <label className="form-label small">Department <span className="text-danger">*</span></label>
                                                            <input type="text" id="mfDept" className="form-control form-control-sm bg-dark text-white" required placeholder="e.g. CSE" />
                                                        </div>
                                                    </div>
                                                    <div className="row g-2 mb-2">
                                                        <div className="col-md-6">
                                                            <label className="form-label small">Mobile Number 1 <span className="text-danger">*</span></label>
                                                            <input type="tel" id="mfPhone1" className="form-control form-control-sm bg-dark text-white" required />
                                                        </div>
                                                        <div className="col-md-6">
                                                            <label className="form-label small">Mobile Number 2 <span className="text-muted">(Optional)</span></label>
                                                            <input type="tel" id="mfPhone2" className="form-control form-control-sm bg-dark text-white" />
                                                        </div>
                                                    </div>
                                                    <div className="row g-2 mb-3">
                                                        <div className="col-12">
                                                            <label className="form-label small">Subject Handling <span className="text-danger">*</span></label>
                                                            <input type="text" id="mfSubjectHandling" className="form-control form-control-sm bg-dark text-white" required placeholder="e.g. Software Engineering" />
                                                        </div>
                                                    </div>
                                                    <button type="submit" className="btn btn-sm btn-warning w-100"><i className="fa-solid fa-plus me-1"></i> Add Faculty</button>
                                                </form>
                                                <hr className="border-secondary my-4" />
                                                <p className="small text-muted text-center mb-0">Use the <strong>"View Full Faculty Details"</strong> option in the navigation bar to manage existing faculty.</p>
                                            </div>
                                            <div className="modal-footer border-secondary">
                                                <button type="button" className="btn btn-secondary" data-bs-dismiss="modal">Close</button>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="timetableBuilderModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary d-flex align-items-center justify-content-between">
                                                <h5 className="modal-title text-primary fw-bold"><i className="fa-solid fa-table me-2"></i> Timetable Builder</h5>
                                                <div>
                                                    <button type="button" className="btn btn-sm btn-outline-primary me-2" onClick={() => window.addBuilderPeriodCol && window.addBuilderPeriodCol()}>
                                                        <i className="fa-solid fa-plus me-1"></i> Add Period
                                                    </button>
                                                    <button type="button" className="btn btn-sm btn-outline-info me-2" onClick={() => window.downloadTimetableExcel && window.downloadTimetableExcel()} style={{ whiteSpace: 'nowrap' }}>
                                                        <i className="fa-solid fa-file-arrow-down me-1"></i> Download Excel
                                                    </button>
                                                    <input type="file" id="importExcelInput" accept=".xlsx, .xls, .csv" style={{ display: "none" }} onChange={(e) => window.importTimetableExcel && window.importTimetableExcel(e)} />
                                                    <button type="button" className="btn btn-sm btn-outline-success me-3" onClick={() => document.getElementById('importExcelInput').click()}>
                                                        <i className="fa-solid fa-file-excel me-1"></i> Import Excel
                                                    </button>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <form id="timetableBuilderForm" onSubmit={(e) => { e.preventDefault(); if (window.saveTimetableBuilder) window.saveTimetableBuilder(); }}>
                                                    <div className="row g-3 mb-4">
                                                        <div className="col-md-6">
                                                            <label className="form-label small text-muted">Class Advisor</label>
                                                            <input type="text" id="ttBuildAdvisor" className="form-control bg-dark text-white border-secondary" placeholder="e.g. Ms.J.Keerthika, AP/CSE" />
                                                        </div>
                                                        <div className="col-md-6">
                                                            <label className="form-label small text-muted">Class Tutors</label>
                                                            <input type="text" id="ttBuildTutors" className="form-control bg-dark text-white border-secondary" placeholder="e.g. Ms.B.Gomathi, Mr.K.Sabarigirivason" />
                                                        </div>
                                                    </div>
                                                    <p className="small text-muted mb-2">Enter Subject / Staff / Venue. Format: <code>Subject, Staff, Venue</code> or just type it in. Leave blank for FREE.</p>
                                                    <div className="table-responsive">
                                                        <table className="table table-dark table-bordered border-secondary table-sm text-center align-middle" style={{ tableLayout: "fixed" }}>
                                                            <thead id="ttBuilderHead">
                                                            </thead>
                                                            <tbody id="ttBuilderGrid">
                                                                {/* Generated by JS */}
                                                            </tbody>
                                                        </table>
                                                    </div>

                                                    <div id="ttBuilderConflictAlert" className="alert alert-danger py-2 px-3 small d-none mt-2 mb-0" role="alert"></div>
                                                    <div className="d-flex justify-content-end gap-2 mt-3">
                                                        <button type="button" className="btn btn-secondary" data-bs-dismiss="modal">Cancel</button>
                                                        <button type="submit" className="btn btn-success"><i className="fa-solid fa-floppy-disk me-1"></i> Save Built Timetable</button>
                                                    </div>
                                                </form>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="adminViewEditTimetableModal" tabIndex="-1">
                                    <div className="modal-dialog modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-pink fw-bold"><i className="fa-solid fa-table-list me-2"></i> View / Edit Timetable</h5>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body">
                                                <form id="adminViewEditTimetableForm" onSubmit={(e) => { e.preventDefault(); if (window.submitAdminViewEditTimetable) window.submitAdminViewEditTimetable(); }}>
                                                    <div className="mb-3">
                                                        <label className="form-label small text-muted">Batch Start Year <span className="text-danger">*</span></label>
                                                        <input type="number" id="avtBatchInput" className="form-control bg-dark text-white border-secondary" min="2020" max="3000" defaultValue="2023" required />
                                                    </div>
                                                    <div className="mb-3">
                                                        <label className="form-label small text-muted">Department <span className="text-danger">*</span></label>
                                                        <select id="avtDeptSelect" className="form-select bg-dark text-white border-secondary" required onChange={(e) => window.avtDeptChanged && window.avtDeptChanged(e.target.value)}>
                                                            <option value="">Select Department...</option>
                                                        </select>
                                                    </div>
                                                    <div className="mb-3">
                                                        <label className="form-label small text-muted">Section <span className="text-danger">*</span></label>
                                                        <select id="avtSectionSelect" className="form-select bg-dark text-white border-secondary" required>
                                                            <option value="">Select Department First...</option>
                                                        </select>
                                                    </div>
                                                    <div className="mb-3">
                                                        <label className="form-label small text-muted">Year <span className="text-danger">*</span></label>
                                                        <select id="avtYearSelect" className="form-select bg-dark text-white border-secondary" required onChange={(e) => {
                                                            const y = parseInt(e.target.value);
                                                            const semSelect = document.getElementById('avtSemesterSelect');
                                                            if (semSelect && !isNaN(y)) {
                                                                semSelect.value = (y * 2 - 1).toString(); // e.g. Year 1 -> Sem 1
                                                            }
                                                        }}>
                                                            <option value="1">1st Year</option>
                                                            <option value="2">2nd Year</option>
                                                            <option value="3">3rd Year</option>
                                                            <option value="4">4th Year</option>
                                                        </select>
                                                    </div>
                                                    <div className="mb-3">
                                                        <label className="form-label small text-muted">Semester <span className="text-danger">*</span></label>
                                                        <select id="avtSemesterSelect" className="form-select bg-dark text-white border-secondary" required>
                                                            <option value="1">I Semester</option>
                                                            <option value="2">II Semester</option>
                                                            <option value="3">III Semester</option>
                                                            <option value="4">IV Semester</option>
                                                            <option value="5">V Semester</option>
                                                            <option value="6">VI Semester</option>
                                                            <option value="7">VII Semester</option>
                                                            <option value="8">VIII Semester</option>
                                                        </select>
                                                    </div>
                                                    <button type="submit" className="btn btn-pink w-100 mt-2 text-white" style={{ backgroundColor: 'var(--bs-pink, #d63384)' }}>View Timetable</button>
                                                </form>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="editAyModal" tabIndex="-1">
                                    <div className="modal-dialog modal-sm modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h6 className="modal-title text-info fw-bold"><i className="fa-solid fa-calendar-days me-2"></i> Edit Academic Year</h6>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body">
                                                <label className="form-label small text-muted">Start Year</label>
                                                <input type="number" id="ayStartYearInput" className="form-control bg-dark text-white border-secondary" min="2020" max="3000" defaultValue="2026" />
                                                <small className="text-muted mt-2 d-block">End year will be calculated automatically.</small>
                                            </div>
                                            <div className="modal-footer border-secondary">
                                                <button type="button" className="btn btn-sm btn-secondary" data-bs-dismiss="modal">Cancel</button>
                                                <button type="button" className="btn btn-sm btn-success" onClick={() => window.saveAcademicYear && window.saveAcademicYear()}>Save changes</button>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="myTimetableModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary d-flex align-items-center justify-content-between">
                                                <h5 className="modal-title text-info fw-bold"><i className="fa-solid fa-calendar-user me-2"></i> Feed Your Timetable</h5>
                                                <div className="d-flex flex-wrap align-items-center gap-2">
                                                    <input type="file" id="importExcelInputFaculty" accept=".xlsx, .xls, .csv" style={{ display: "none" }} onChange={(e) => window.importFacultyTimetableExcel && window.importFacultyTimetableExcel(e)} />
                                                    <button type="button" className="btn btn-sm btn-outline-primary" onClick={() => window.addFacultyPeriodCol && window.addFacultyPeriodCol()}>
                                                        <i className="fa-solid fa-plus me-1"></i> Add Period
                                                    </button>
                                                    <button type="button" className="btn btn-sm btn-outline-info" onClick={() => window.downloadFacultyTimetableExcel && window.downloadFacultyTimetableExcel()} style={{ whiteSpace: 'nowrap' }}>
                                                        <i className="fa-solid fa-file-arrow-down me-1"></i> Download Excel
                                                    </button>
                                                    <button type="button" className="btn btn-sm btn-outline-success me-2" onClick={() => document.getElementById('importExcelInputFaculty')?.click()}>
                                                        <i className="fa-solid fa-file-excel me-1"></i> Import Excel
                                                    </button>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body p-3">
                                                <div id="facultyAiUploadCard" className="p-3 rounded border border-info bg-secondary bg-opacity-10 mb-3">
                                                    <label className="form-label fw-bold text-info mb-2">
                                                        <i className="fa-solid fa-cloud-arrow-up me-2"></i>Step 1: Upload Timetable PDF or Image
                                                    </label>
                                                    <div className="d-flex flex-wrap align-items-center gap-2">
                                                        <input
                                                            type="file"
                                                            id="importPdfImageInputFaculty"
                                                            accept=".pdf,.png,.jpg,.jpeg,.webp"
                                                            className="form-control form-control-sm bg-dark text-white border-secondary"
                                                            style={{ maxWidth: "420px" }}
                                                            onChange={(e) => window.importFacultyTimetablePdfOrImage && window.importFacultyTimetablePdfOrImage(e)}
                                                        />
                                                        <span className="small text-muted">Supports `.pdf`, `.png`, `.jpg`, `.jpeg`, `.webp`</span>
                                                    </div>
                                                    <div id="facultyAiExtractStatus" className="small mt-2 d-none"></div>
                                                </div>
                                                <div id="facultyAiPreviewWrap" className="mb-3 d-none">
                                                    <div className="d-flex justify-content-between align-items-center mb-1">
                                                        <span className="small fw-bold text-info"><i className="fa-solid fa-image me-1"></i> Extracted Image Preview</span>
                                                        <button type="button" className="btn btn-xs btn-outline-secondary py-0 px-2" onClick={() => document.getElementById('facultyAiPreviewImg')?.classList.toggle('d-none')}>Toggle Image</button>
                                                    </div>
                                                    <div className="text-center p-2 rounded border border-secondary bg-black bg-opacity-50">
                                                        <img id="facultyAiPreviewImg" alt="Extracted timetable preview" style={{ maxHeight: "240px", maxWidth: "100%", objectFit: "contain" }} />
                                                    </div>
                                                </div>
                                                <form id="myTimetableForm" onSubmit={(e) => { e.preventDefault(); if (window.saveMyTimetable) window.saveMyTimetable(); }}>
                                                    <p className="small text-muted mb-2">Enter Subject / Class / Venue. Format: <code>Subject, Class, Venue</code> or just type it in. Leave blank for FREE.</p>
                                                    <div className="table-responsive">
                                                        <table className="table table-dark table-bordered border-secondary table-sm text-center align-middle" style={{ tableLayout: "fixed" }}>
                                                            <thead id="myTimetableHead">
                                                            </thead>
                                                            <tbody id="myTimetableBody">
                                                                {/* Generated by JS */}
                                                            </tbody>
                                                        </table>
                                                    </div>

                                                    <div className="d-flex justify-content-end gap-2 mt-3">
                                                        <button type="button" className="btn btn-secondary" data-bs-dismiss="modal">Cancel</button>
                                                        <button type="submit" className="btn btn-success"><i className="fa-solid fa-floppy-disk me-1"></i> Save Timetable</button>
                                                    </div>
                                                </form>
                                            </div>
                                        </div>
                                    </div>
                                </div>
                                <div className="modal fade" id="adminFacultyDetailsModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-warning fw-bold"><i className="fa-solid fa-address-card me-2"></i> Enrolled Faculty Details</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body p-0">
                                                <div className="d-flex mb-3 gap-2 px-3 pt-3">
                                                    <div className="input-group">
                                                        <span className="input-group-text bg-dark text-secondary border-secondary"><i className="fa-solid fa-magnifying-glass"></i></span>
                                                        <input type="text" className="form-control bg-dark text-white border-secondary" id="adminFacultySearchInput" placeholder="Enter faculty username (e.g., fkeerj012345) to search..." onKeyDown={(e) => { if (e.key === 'Enter') window.searchAdminFacultyDetails?.(); }} />
                                                        <button className="btn btn-primary" type="button" onClick={() => window.searchAdminFacultyDetails?.()}>Search</button>
                                                    </div>
                                                </div>
                                                <div className="table-responsive">
                                                    <table className="table table-dark table-striped table-hover align-middle mb-0 text-center">
                                                        <thead className="sticky-top" style={{ backgroundColor: "#1e1e1e" }}>
                                                            <tr>
                                                                <th><i className="fa-solid fa-id-card me-1 text-info"></i>Faculty Profile</th>
                                                                <th><i className="fa-solid fa-building-columns me-1 text-warning"></i>Department & Subject</th>
                                                                <th><i className="fa-solid fa-envelope me-1 text-primary"></i>College Email</th>
                                                                <th><i className="fa-solid fa-phone me-1 text-success"></i>Contact Numbers</th>
                                                                <th><i className="fa-solid fa-gear me-1 text-secondary"></i>Action</th>
                                                            </tr>
                                                        </thead>
                                                        <tbody id="adminFacultyDetailsBody">
                                                            <tr><td colSpan="7" className="text-center text-muted py-4">No faculty enrolled yet.</td></tr>
                                                        </tbody>
                                                    </table>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="manageAnnouncementsModal" tabIndex="-1">
                                    <div className="modal-dialog modal-lg modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-success fw-bold"><i className="fa-solid fa-bullhorn me-2"></i> Manage Announcements</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <div className="mb-4">
                                                    <label className="form-label text-warning small">Post New Announcement</label>
                                                    <div className="input-group">
                                                        <input type="text" id="newAnnouncementInput" className="form-control bg-dark text-white border-secondary" placeholder="e.g., Tomorrow is a holiday due to the festival..." />
                                                        <button className="btn btn-success" type="button" onClick={() => window.addAnnouncement && window.addAnnouncement()}>Post</button>
                                                    </div>
                                                </div>
                                                <h6 className="text-light fw-bold border-bottom border-secondary pb-2 mb-3">Active Announcements</h6>
                                                <div className="table-responsive">
                                                    <table className="table table-dark table-striped table-hover align-middle mb-0 text-center">
                                                        <thead className="sticky-top" style={{ backgroundColor: "#1e1e1e" }}>
                                                            <tr>
                                                                <th style={{ width: "80%" }}>Announcement Text</th>
                                                                <th>Action</th>
                                                            </tr>
                                                        </thead>
                                                        <tbody id="manageAnnouncementsBody">
                                                            <tr><td colSpan="2" className="text-center text-muted py-4">Loading announcements...</td></tr>
                                                        </tbody>
                                                    </table>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="assignTaskModal" tabIndex="-1">
                                    <div className="modal-dialog modal-lg modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-primary fw-bold"><i className="fa-solid fa-list-check me-2"></i> Assign Task to Class</h5>
                                                <div>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body">
                                                <div className="mb-4">
                                                    <label className="form-label text-warning small">Assign New Task</label>
                                                    <div className="row g-2 mb-2">
                                                        <div className="col-md-4">
                                                            <select id="newTaskSectionInput" className="form-select bg-dark text-white border-secondary">
                                                                <option value="">Loading sections...</option>
                                                            </select>
                                                        </div>
                                                        <div className="col-md-8">
                                                            <div className="input-group">
                                                                <input type="text" id="newTaskInput" className="form-control bg-dark text-white border-secondary" placeholder="e.g., Complete Chapter 3 exercises by tomorrow..." />
                                                                <button className="btn btn-primary" type="button" onClick={() => window.addAssignTask && window.addAssignTask()}>Assign</button>
                                                            </div>
                                                        </div>
                                                    </div>
                                                </div>
                                                <h6 className="text-light fw-bold border-bottom border-secondary pb-2 mb-3">Active Tasks</h6>
                                                <div className="table-responsive">
                                                    <table className="table table-dark table-striped table-hover align-middle mb-0 text-center">
                                                        <thead className="sticky-top" style={{ backgroundColor: "#1e1e1e" }}>
                                                            <tr>
                                                                <th style={{ width: "25%" }}>Section</th>
                                                                <th style={{ width: "55%" }}>Task Message</th>
                                                                <th>Action</th>
                                                            </tr>
                                                        </thead>
                                                        <tbody id="assignTasksBody">
                                                            <tr><td colSpan="3" className="text-center text-muted py-4">Loading tasks...</td></tr>
                                                        </tbody>
                                                    </table>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="studentTasksModal" tabIndex="-1">
                                    <div className="modal-dialog modal-lg modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title fw-bold text-warning"><i className="fa-solid fa-list-check me-2"></i> My Class Tasks</h5>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body p-4">
                                                <div className="alert alert-info border-info bg-dark text-info mb-4">
                                                    <i className="fa-solid fa-circle-info me-2"></i> These tasks are assigned by faculty for your class section.
                                                </div>
                                                <div id="studentTasksList" className="d-flex flex-column gap-3">
                                                    <div className="text-center text-muted py-4">Loading tasks...</div>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="shareAppModal" tabIndex="-1">
                                    <div className="modal-dialog modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title fw-bold text-info"><i className="fa-solid fa-share-nodes me-2"></i> Share App</h5>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body text-center">
                                                <p className="text-muted small mb-3">Scan this QR Code to directly open the login page on your mobile device:</p>
                                                <div className="bg-white p-2 d-inline-block rounded mb-3 shadow" id="qrCodeContainer">
                                                    <img id="loginQrCodeImage" alt="Login QR Code" style={{ width: "160px", height: "160px", objectFit: "contain" }} />
                                                </div>

                                                <div className="input-group input-group-sm mb-4 mx-auto" style={{ maxWidth: "300px" }}>
                                                    <input type="text" id="shareAppLinkInput" className="form-control bg-dark text-white border-secondary" readOnly />
                                                    <button className="btn btn-outline-secondary" type="button" onClick={() => {
                                                        const link = document.getElementById('shareAppLinkInput').value;
                                                        navigator.clipboard.writeText(link);
                                                        alert('Link copied!');
                                                    }}>
                                                        <i className="fa-solid fa-copy"></i>
                                                    </button>
                                                </div>

                                                <p className="text-muted small mb-3">Or share via link:</p>
                                                <div className="d-flex justify-content-center gap-3">
                                                    <button className="btn btn-outline-success rounded-circle" style={{ width: "50px", height: "50px" }} onClick={() => window.shareViaWhatsApp && window.shareViaWhatsApp()} title="WhatsApp">
                                                        <i className="fa-brands fa-whatsapp fs-4"></i>
                                                    </button>
                                                    <button className="btn btn-outline-primary rounded-circle" style={{ width: "50px", height: "50px" }} onClick={() => window.shareViaMessage && window.shareViaMessage()} title="Message (SMS)">
                                                        <i className="fa-solid fa-comment-sms fs-4"></i>
                                                    </button>
                                                    <button className="btn btn-outline-light rounded-circle" style={{ width: "50px", height: "50px" }} onClick={() => window.shareViaWebAPI && window.shareViaWebAPI()} title="More Options / Copy Link">
                                                        <i className="fa-solid fa-share fs-4"></i>
                                                    </button>
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                <div className="modal fade" id="manageClassTtModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary d-flex align-items-center justify-content-between">
                                                <h5 className="modal-title text-info fw-bold"><i className="fa-solid fa-users-rectangle me-2"></i> Manage Student Class Timetable</h5>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body p-4">
                                                <div className="row mb-4 align-items-end">
                                                    <div className="col-md-3">
                                                        <label className="form-label text-muted small">Year</label>
                                                        <select id="mcYearSelect" className="form-select bg-dark text-white border-secondary" defaultValue="II" onChange={() => window.loadManageClassTt && window.loadManageClassTt()}>
                                                            <option value="I">I</option>
                                                            <option value="II">II</option>
                                                            <option value="III">III</option>
                                                            <option value="IV">IV</option>
                                                        </select>
                                                    </div>
                                                    <div className="col-md-3">
                                                        <label className="form-label text-muted small">Department</label>
                                                        <select id="mcDeptSelect" className="form-select bg-dark text-white border-secondary" defaultValue="CSE" onChange={() => window.loadManageClassTt && window.loadManageClassTt()}>
                                                            <option value="CSE">CSE</option>
                                                            <option value="IT">IT</option>
                                                            <option value="ECE">ECE</option>
                                                            <option value="EEE">EEE</option>
                                                            <option value="MECH">MECH</option>
                                                            <option value="AIML">AIML</option>
                                                            <option value="AIDS">AIDS</option>
                                                            <option value="CSBS">CSBS</option>
                                                        </select>
                                                    </div>
                                                    <div className="col-md-3">
                                                        <label className="form-label text-muted small">Section</label>
                                                        <select id="mcSecSelect" className="form-select bg-dark text-white border-secondary" defaultValue="C" onChange={() => window.loadManageClassTt && window.loadManageClassTt()}>
                                                            <option value="A">A</option>
                                                            <option value="B">B</option>
                                                            <option value="C">C</option>
                                                        </select>
                                                    </div>
                                                    <div className="col-md-3">
                                                        <button className="btn btn-outline-info w-100" onClick={() => window.loadManageClassTt && window.loadManageClassTt()}>
                                                            <i className="fa-solid fa-magnifying-glass me-1"></i> Load Timetable
                                                        </button>
                                                    </div>
                                                </div>

                                                <div id="mcTtGridContainer" className="d-none">
                                                    <div className="d-flex justify-content-between align-items-center mb-2">
                                                        <h6 className="text-warning mb-0" id="mcTtTitle">Editing: II CSE C</h6>
                                                        <div>
                                                            <button className="btn btn-sm btn-outline-primary me-2" onClick={() => window.mcAddPeriodCol && window.mcAddPeriodCol()}>
                                                                <i className="fa-solid fa-plus me-1"></i> Add Period
                                                            </button>
                                                        </div>
                                                    </div>
                                                    <div className="table-responsive">
                                                        <table className="table table-dark table-bordered border-secondary text-center align-middle" id="mcTtTable">
                                                            <thead id="mcTtHead">
                                                            </thead>
                                                            <tbody id="mcTtBody">
                                                            </tbody>
                                                        </table>
                                                    </div>
                                                </div>
                                            </div>
                                            <div className="modal-footer border-secondary">
                                                <button type="button" className="btn btn-outline-secondary" data-bs-dismiss="modal">Cancel</button>
                                                <button type="button" className="btn btn-warning fw-bold" onClick={() => window.saveManageClassTt && window.saveManageClassTt()}>
                                                    <i className="fa-solid fa-floppy-disk me-1"></i> Save Class Timetable
                                                </button>
                                            </div>
                                        </div>
                                    </div>
                                </div>



                                {/* ===== Admin: View & Edit Faculty Timetable Modal ===== */}
                                <div className="modal fade" id="adminFacultyTimetableModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary d-flex align-items-center justify-content-between">
                                                <h5 className="modal-title text-info fw-bold">
                                                    <i className="fa-solid fa-calendar-week me-2"></i> View &amp; Edit Faculty Timetable
                                                </h5>
                                                <div className="d-flex align-items-center gap-2">
                                                    <button type="button" className="btn btn-sm btn-outline-primary" onClick={() => window.addAdminFacultyPeriodCol?.()}>
                                                        <i className="fa-solid fa-plus me-1"></i> Add Period
                                                    </button>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                            </div>
                                            <div className="modal-body p-3">
                                                <div className="row g-2 mb-3 align-items-end">
                                                    <div className="col-md-5">
                                                        <label className="form-label small text-muted mb-1">Select Faculty Member</label>
                                                        <select id="adminFacTtSelect" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.loadAdminFacultyTimetable?.()}>
                                                            <option value="">-- Loading Faculty --</option>
                                                        </select>
                                                    </div>
                                                    <div className="col-md-3">
                                                        <label className="form-label small text-muted mb-1">Notify Day</label>
                                                        <select id="adminFacTtNotifyDay" className="form-select form-select-sm bg-dark text-white border-secondary" defaultValue="AUTO">
                                                            <option value="AUTO">Auto-detect changed day(s)</option>
                                                            <option value="Monday">Monday</option>
                                                            <option value="Tuesday">Tuesday</option>
                                                            <option value="Wednesday">Wednesday</option>
                                                            <option value="Thursday">Thursday</option>
                                                            <option value="Friday">Friday</option>
                                                            <option value="Saturday">Saturday</option>
                                                        </select>
                                                    </div>
                                                    <div className="col-md-4">
                                                        <label className="form-label small text-muted mb-1">Change Note (sent to faculty)</label>
                                                        <input type="text" id="adminFacTtNote" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="e.g. Room shifted to SF 05" />
                                                    </div>
                                                </div>

                                                <div id="adminFacTtMeta" className="small text-info mb-2"></div>
                                                <div id="adminFacTtAlert" className="alert d-none small py-2 mb-2"></div>

                                                <div className="p-3 rounded border border-info bg-secondary bg-opacity-10 mb-3">
                                                    <label htmlFor="adminFacTtUploadInput" className="form-label fw-bold text-info mb-2">
                                                        <i className="fa-solid fa-cloud-arrow-up me-2"></i>Step 1: Upload Faculty Timetable PDF or Image
                                                    </label>
                                                    <div className="d-flex flex-wrap align-items-center gap-2">
                                                        <input
                                                            type="file"
                                                            id="adminFacTtUploadInput"
                                                            accept=".pdf,.png,.jpg,.jpeg,.webp"
                                                            className="form-control form-control-sm bg-dark text-white border-secondary"
                                                            style={{ maxWidth: "420px" }}
                                                            onChange={(e) => window.importAdminFacultyTimetablePdfOrImage?.(e)}
                                                        />
                                                        <span className="small text-muted">Supports `.pdf`, `.png`, `.jpg`, `.jpeg`, `.webp`</span>
                                                    </div>
                                                    <div id="adminFacTtUploadStatus" className="small mt-2 d-none"></div>
                                                    <div className="small text-muted mt-2">
                                                        Upload replaces the selected faculty's full weekly timetable, including clearing empty periods. Review the extracted Subject, Class, and Venue cells below, then save to update both Faculty and Student/Class timetables.
                                                    </div>
                                                </div>
                                                <div id="adminFacTtUploadPreviewWrap" className="mb-3 d-none">
                                                    <div className="d-flex justify-content-between align-items-center mb-1">
                                                        <span className="small fw-bold text-info"><i className="fa-solid fa-image me-1"></i>Extracted Image Preview</span>
                                                        <button type="button" className="btn btn-xs btn-outline-secondary py-0 px-2" onClick={() => document.getElementById('adminFacTtUploadPreviewImg')?.classList.toggle('d-none')}>Toggle Image</button>
                                                    </div>
                                                    <div className="text-center p-2 rounded border border-secondary bg-black bg-opacity-50">
                                                        <img id="adminFacTtUploadPreviewImg" alt="Faculty timetable upload preview" style={{ maxHeight: "240px", maxWidth: "100%", objectFit: "contain" }} />
                                                    </div>
                                                </div>

                                                <form id="adminFacultyTimetableForm" onSubmit={(e) => { e.preventDefault(); window.saveAdminFacultyTimetable?.(); }}>
                                                    <p className="small text-muted mb-2">
                                                        Format: <code>Subject, Class, Venue</code> (e.g. <code>JAVA, II CSE C, SF 04</code>). Leave blank for <code>FREE</code>.
                                                    </p>
                                                    <div className="table-responsive">
                                                        <table className="table table-dark table-bordered border-secondary table-sm text-center align-middle" style={{ tableLayout: "fixed" }}>
                                                            <thead id="adminFacTtHead"></thead>
                                                            <tbody id="adminFacTtBody">
                                                                <tr><td colSpan="10" className="text-center text-muted py-4">Select a faculty member to view or edit their timetable.</td></tr>
                                                            </tbody>
                                                        </table>
                                                    </div>
                                                    <div className="d-flex justify-content-end gap-2 mt-3">
                                                        <button type="button" className="btn btn-secondary" data-bs-dismiss="modal">Close</button>
                                                        <button type="submit" className="btn btn-warning fw-bold">
                                                            <i className="fa-solid fa-bell me-1"></i> Save Changes &amp; Notify Faculty
                                                        </button>
                                                    </div>
                                                </form>
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                {/* ===== Admin: Upload PDF/Image & Assign Class Timetable Modal ===== */}
                                <div className="modal fade" id="adminUploadAssignTtModal" tabIndex="-1">
                                    <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                        <div className="modal-content bg-dark text-white border-secondary">
                                            <div className="modal-header border-secondary">
                                                <h5 className="modal-title text-info fw-bold">
                                                    <i className="fa-solid fa-file-arrow-up me-2"></i> Upload Timetable (PDF / Image) &amp; Assign to Class
                                                </h5>
                                                <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                            </div>
                                            <div className="modal-body p-4">
                                                <div className="p-3 rounded border border-info bg-secondary bg-opacity-10 mb-3">
                                                    <label className="form-label fw-bold text-info mb-2">
                                                        <i className="fa-solid fa-cloud-arrow-up me-2"></i>Step 1: Upload Timetable PDF or Image
                                                    </label>
                                                    <div className="d-flex flex-wrap align-items-center gap-2">
                                                        <input
                                                            type="file"
                                                            id="uatFileInput"
                                                            accept=".pdf,.png,.jpg,.jpeg,.webp"
                                                            className="form-control form-control-sm bg-dark text-white border-secondary"
                                                            style={{ maxWidth: "420px" }}
                                                            onChange={(e) => window.handleUploadAssignTtFile?.(e)}
                                                        />
                                                        <span className="small text-muted">Supports `.pdf`, `.png`, `.jpg`, `.jpeg`, `.webp`</span>
                                                    </div>
                                                    <div id="uatExtractStatus" className="small mt-2 d-none"></div>
                                                </div>

                                                <div id="uatDetailsSection" className="d-none">
                                                    <div className="p-3 rounded border border-warning bg-dark mb-3">
                                                        <div className="d-flex justify-content-between align-items-center mb-2">
                                                            <h6 className="fw-bold text-warning mb-0">
                                                                <i className="fa-solid fa-graduation-cap me-2"></i>Step 2: Select Class, Year, Section &amp; Class Advisor
                                                            </h6>
                                                            <span className="badge bg-info text-dark" id="uatTargetSectionBadge">II CSE C</span>
                                                        </div>
                                                        <div className="row g-2">
                                                            <div className="col-md-2">
                                                                <label className="form-label small text-muted mb-1">Class / Dept *</label>
                                                                <select id="uatDeptSelect" className="form-select form-select-sm bg-dark text-white border-secondary" defaultValue="CSE" onChange={() => window.updateUploadAssignSectionBadge?.()}>
                                                                    <option value="CSE">CSE</option>
                                                                    <option value="IT">IT</option>
                                                                    <option value="AI&DS">AI&amp;DS</option>
                                                                    <option value="AI&ML">AI&amp;ML</option>
                                                                    <option value="ECE">ECE</option>
                                                                    <option value="EEE">EEE</option>
                                                                    <option value="MECH">MECH</option>
                                                                    <option value="CSBS">CSBS</option>
                                                                </select>
                                                            </div>
                                                            <div className="col-md-2">
                                                                <label className="form-label small text-muted mb-1">Year *</label>
                                                                <select id="uatYearSelect" className="form-select form-select-sm bg-dark text-white border-secondary" defaultValue="II" onChange={() => window.updateUploadAssignSectionBadge?.()}>
                                                                    <option value="I">I Year</option>
                                                                    <option value="II">II Year</option>
                                                                    <option value="III">III Year</option>
                                                                    <option value="IV">IV Year</option>
                                                                </select>
                                                            </div>
                                                            <div className="col-md-2">
                                                                <label className="form-label small text-muted mb-1">Semester *</label>
                                                                <select id="uatSemSelect" className="form-select form-select-sm bg-dark text-white border-secondary" defaultValue="3" onChange={() => window.updateUploadAssignSectionBadge?.()}>
                                                                    <option value="1">Sem 1</option>
                                                                    <option value="2">Sem 2</option>
                                                                    <option value="3">Sem 3</option>
                                                                    <option value="4">Sem 4</option>
                                                                    <option value="5">Sem 5</option>
                                                                    <option value="6">Sem 6</option>
                                                                    <option value="7">Sem 7</option>
                                                                    <option value="8">Sem 8</option>
                                                                </select>
                                                            </div>
                                                            <div className="col-md-2">
                                                                <label className="form-label small text-muted mb-1">Section *</label>
                                                                <input type="text" id="uatSecInput" list="uatSecSuggestions" className="form-control form-control-sm bg-dark text-white border-secondary" defaultValue="C" placeholder="e.g. A, B, C" onInput={() => window.updateUploadAssignSectionBadge?.()} required />
                                                                <datalist id="uatSecSuggestions">
                                                                    <option value="A" />
                                                                    <option value="B" />
                                                                    <option value="C" />
                                                                    <option value="D" />
                                                                </datalist>
                                                            </div>
                                                            <div className="col-md-4">
                                                                <label className="form-label small text-muted mb-1">Class Advisor *</label>
                                                                <select id="uatAdvisorSelect" className="form-select form-select-sm bg-dark text-white border-secondary">
                                                                    <option value="">-- Select Class Advisor --</option>
                                                                </select>
                                                            </div>
                                                        </div>
                                                    </div>

                                                        <div id="uatPreviewImgWrap" className="mb-3 d-none">
                                                            <div className="d-flex justify-content-between align-items-center mb-1">
                                                                <span className="small fw-bold text-info"><i className="fa-solid fa-image me-1"></i> Extracted Image Preview</span>
                                                                <button type="button" className="btn btn-xs btn-outline-secondary py-0 px-2" onClick={() => document.getElementById('uatPreviewImg')?.classList.toggle('d-none')}>Toggle Image</button>
                                                            </div>
                                                            <div className="text-center p-2 rounded border border-secondary bg-black bg-opacity-50">
                                                                <img id="uatPreviewImg" alt="Extracted timetable preview" style={{ maxHeight: "240px", maxWidth: "100%", objectFit: "contain" }} />
                                                            </div>
                                                        </div>

                                                        <form id="uatAssignForm" onSubmit={(e) => { e.preventDefault(); window.assignUploadedClassTimetable?.(); }}>
                                                            <div className="d-flex justify-content-between align-items-center mb-2">
                                                                <span className="small fw-bold text-success"><i className="fa-solid fa-table me-1"></i> Extracted Timetable (Verify or Edit: <code>Subject, Faculty, Venue</code>)</span>
                                                            </div>
                                                            <div className="table-responsive">
                                                                <table className="table table-dark table-bordered border-secondary table-sm text-center align-middle" style={{ tableLayout: "fixed" }}>
                                                                    <thead>
                                                                        <tr>
                                                                            <th style={{ width: "95px" }}>Day</th>
                                                                            <th>Period 1</th>
                                                                            <th>Period 2</th>
                                                                            <th>Period 3</th>
                                                                            <th>Period 4</th>
                                                                            <th>Period 5</th>
                                                                            <th>Period 6</th>
                                                                            <th>Period 7</th>
                                                                        </tr>
                                                                    </thead>
                                                                    <tbody id="uatGridBody"></tbody>
                                                                </table>
                                                            </div>
                                                            <div id="uatAssignAlert" className="alert d-none small py-2 mt-2 mb-0"></div>
                                                            <div className="d-flex justify-content-end gap-2 mt-3">
                                                                <button type="button" className="btn btn-secondary" data-bs-dismiss="modal">Close</button>
                                                                <button type="submit" id="uatAssignBtn" className="btn btn-success fw-bold">
                                                                    <i className="fa-solid fa-check me-1"></i> Assign Timetable to Class
                                                                </button>
                                                            </div>
                                                        </form>
                                                    </div>
                                                </div>
                                            </div>
                                        </div>
                                    </div>

                                    {/* ===== Admin: View Updated Student Timetable (Year / Section / Class / Dept) ===== */}
                                    <div className="modal fade" id="adminViewStudentTtModal" tabIndex="-1">
                                        <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                            <div className="modal-content bg-dark text-white border-secondary">
                                                <div className="modal-header border-secondary d-flex align-items-center justify-content-between">
                                                    <h5 className="modal-title text-success fw-bold">
                                                        <i className="fa-solid fa-table-cells me-2"></i> View Updated Student Timetable
                                                    </h5>
                                                    <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                </div>
                                                <div className="modal-body p-4">
                                                    <div className="p-3 rounded border border-secondary bg-secondary bg-opacity-10 mb-3">
                                                        <div className="row g-2 align-items-end">
                                                            <div className="col-md-2">
                                                                <label className="form-label small text-muted mb-1">Department</label>
                                                                <select id="vstDeptSelect" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.onVstFilterChange?.('dept')}>
                                                                    <option value="CSE">CSE</option>
                                                                </select>
                                                            </div>
                                                            <div className="col-md-2">
                                                                <label className="form-label small text-muted mb-1">Year</label>
                                                                <select id="vstYearSelect" className="form-select form-select-sm bg-dark text-white border-secondary" defaultValue="II" onChange={() => window.onVstFilterChange?.('year')}>
                                                                    <option value="I">I Year</option>
                                                                    <option value="II">II Year</option>
                                                                    <option value="III">III Year</option>
                                                                    <option value="IV">IV Year</option>
                                                                </select>
                                                            </div>
                                                            <div className="col-md-2">
                                                                <label className="form-label small text-muted mb-1">Class / Program</label>
                                                                <select id="vstClassSelect" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.onVstFilterChange?.('class')}>
                                                                    <option value="">All Classes</option>
                                                                </select>
                                                            </div>
                                                            <div className="col-md-2">
                                                                <label className="form-label small text-muted mb-1">Section</label>
                                                                <select id="vstSectionSelect" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.loadAdminViewStudentTt?.()}>
                                                                    <option value="A">A</option>
                                                                </select>
                                                            </div>
                                                            <div className="col-md-2">
                                                                <label className="form-label small text-muted mb-1">Semester</label>
                                                                <select id="vstSemSelect" className="form-select form-select-sm bg-dark text-white border-secondary" defaultValue="" onChange={() => window.loadAdminViewStudentTt?.()}>
                                                                    <option value="">Active Sem</option>
                                                                    <option value="1">Sem 1</option>
                                                                    <option value="2">Sem 2</option>
                                                                    <option value="3">Sem 3</option>
                                                                    <option value="4">Sem 4</option>
                                                                    <option value="5">Sem 5</option>
                                                                    <option value="6">Sem 6</option>
                                                                    <option value="7">Sem 7</option>
                                                                    <option value="8">Sem 8</option>
                                                                </select>
                                                            </div>
                                                            <div className="col-md-2 d-grid">
                                                                <button type="button" className="btn btn-sm btn-success fw-semibold" onClick={() => window.loadAdminViewStudentTt?.()}>
                                                                    <i className="fa-solid fa-magnifying-glass me-1"></i> View TT
                                                                </button>
                                                            </div>
                                                        </div>
                                                    </div>

                                                        <div id="vstMetaBar" className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-2 small text-info"></div>
                                                        <div id="vstAlert" className="alert d-none small py-2 mb-2"></div>

                                                        <div className="table-responsive mb-3">
                                                            <table className="tt-table student-view-tt w-100">
                                                                <thead>
                                                                    <tr>
                                                                        <th style={{ width: "95px" }}>Day Order</th>
                                                                        <th>1<br /><small className="text-dim">08.40 - 09.40</small></th>
                                                                        <th>2<br /><small className="text-dim">09.40 - 10.40</small></th>
                                                                        <th className="text-warning text-center" style={{ width: "35px", lineHeight: "1.2", padding: "0.25rem" }}>10.40<br />-<br />11.00</th>
                                                                        <th>3<br /><small className="text-dim">11.00 - 12.00</small></th>
                                                                        <th>4<br /><small className="text-dim">12.00 - 01.00</small></th>
                                                                        <th className="text-warning text-center" style={{ width: "35px", lineHeight: "1.2", padding: "0.25rem" }}>01.00<br />-<br />01.40</th>
                                                                        <th>5<br /><small className="text-dim">01.40 - 02.30</small></th>
                                                                        <th>ACT<br /><small className="text-dim">Activity</small></th>
                                                                        <th>6<br /><small className="text-dim">02.30 - 03.20</small></th>
                                                                        <th>7<br /><small className="text-dim">03.20 - 04.10</small></th>
                                                                    </tr>
                                                                </thead>
                                                                <tbody id="vstGridBody">
                                                                    <tr><td colSpan="11" className="text-center text-muted py-4">Select Department, Year, Class, and Section to view the updated student timetable.</td></tr>
                                                                </tbody>
                                                            </table>
                                                        </div>

                                                        <div className="border-top border-secondary pt-3">
                                                            <h6 className="small fw-bold text-warning mb-2"><i className="fa-solid fa-book-bookmark me-1"></i> Course &amp; Faculty Incharge Reference</h6>
                                                            <div className="table-responsive">
                                                                <table className="table table-dark table-bordered border-secondary table-sm align-middle small mb-0">
                                                                    <thead>
                                                                        <tr>
                                                                            <th>Subject</th>
                                                                            <th>Code</th>
                                                                            <th>Faculty Incharge</th>
                                                                            <th>Venue</th>
                                                                            <th>Periods / Week</th>
                                                                        </tr>
                                                                    </thead>
                                                                    <tbody id="vstRefBody"></tbody>
                                                                </table>
                                                            </div>
                                                        </div>
                                                    </div>
                                                    <div className="modal-footer border-secondary">
                                                        <button type="button" className="btn btn-secondary" data-bs-dismiss="modal">Close</button>
                                                    </div>
                                                </div>
                                            </div>
                                        </div>

                                        {/* ===== Class Document Preview Modal (PDF / Image) ===== */}
                                        <div className="modal fade" id="classDocPreviewModal" tabIndex="-1">
                                            <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                                <div className="modal-content bg-dark text-white border-secondary">
                                                    <div className="modal-header border-secondary">
                                                        <h5 className="modal-title text-info fw-bold" id="classDocPreviewTitle">
                                                            <i className="fa-solid fa-file-lines me-2"></i> Class Document Preview
                                                        </h5>
                                                        <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                    </div>
                                                    <div className="modal-body p-3 text-center" id="classDocPreviewBody" style={{ minHeight: "420px" }}>
                                                    </div>
                                                    <div className="modal-footer border-secondary">
                                                        <button type="button" className="btn btn-outline-info btn-sm" id="classDocPreviewDownloadBtn">
                                                            <i className="fa-solid fa-download me-1"></i> Download File
                                                        </button>
                                                        <button type="button" className="btn btn-secondary btn-sm" data-bs-dismiss="modal">Close</button>
                                                    </div>
                                                </div>
                                            </div>
                                        </div>

                                        {/* ===== User Email Registration & 6-Digit OTP Verification Modal ===== */}
                                        <div className="modal fade" id="emailVerificationModal" tabIndex="-1">
                                            <div className="modal-dialog modal-dialog-centered">
                                                <div className="modal-content bg-dark text-white border-info">
                                                    <div className="modal-header border-secondary">
                                                        <h5 className="modal-title fw-bold text-info">
                                                            <i className="fa-solid fa-envelope-circle-check me-2"></i> Email Alerts &amp; OTP Verification
                                                        </h5>
                                                        <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                    </div>
                                                    <div className="modal-body p-4">
                                                        <div id="evStatusBox" className="alert alert-secondary small py-2 mb-3">Loading email subscription status...</div>
                                                        <div id="evAlert" className="alert d-none small py-2 mb-3"></div>

                                                        <div className="form-check form-switch mb-3">
                                                            <input className="form-check-input" type="checkbox" id="evNotifToggle" onChange={(e) => window.toggleEmailSubscriptionAlerts?.(e.target.checked)} />
                                                            <label className="form-check-label small fw-semibold" htmlFor="evNotifToggle">Receive automatic timetable change email notifications</label>
                                                        </div>

                                                        <form onSubmit={(e) => { e.preventDefault(); window.sendEmailOtpRequest?.(); }} className="mb-3">
                                                            <label className="form-label small text-muted">Register / Update Email Address (no email password required)</label>
                                                            <div className="input-group input-group-sm">
                                                                <input type="email" id="evEmailInput" className="form-control bg-dark text-white border-secondary" placeholder="e.g. yourname@gmail.com" required />
                                                                <button type="submit" id="evSendOtpBtn" className="btn btn-info text-dark fw-bold">Send 6-Digit OTP</button>
                                                            </div>
                                                        </form>

                                                        <form onSubmit={(e) => { e.preventDefault(); window.verifyEmailOtpCode?.(); }}>
                                                            <label className="form-label small text-muted">Enter 6-Digit OTP</label>
                                                            <div className="input-group input-group-sm">
                                                                <input type="text" id="evOtpInput" maxLength="6" pattern="\d{6}" className="form-control bg-dark text-white border-secondary text-center fw-bold" placeholder="6-digit OTP" required />
                                                                <button type="submit" id="evVerifyOtpBtn" className="btn btn-success fw-bold">Verify Email</button>
                                                            </div>
                                                        </form>

                                                        {isAdmin && (
                                                            <div className="mt-4 pt-3 border-top border-secondary">
                                                                <div className="d-flex justify-content-between align-items-center mb-2">
                                                                    <h6 className="small fw-bold text-warning mb-0"><i className="fa-solid fa-server me-1"></i> Email Provider Settings (Brevo / SMTP)</h6>
                                                                    <button type="button" className="btn btn-xs btn-outline-info py-0 px-2" onClick={() => window.loadAdminEmailProviderConfig?.()}>Load</button>
                                                                </div>
                                                                <div id="ttcEmailCfgStatus" className="alert alert-secondary small py-2 mb-2">Click Load to check active mail provider.</div>
                                                                <div id="ttcEmailCfgAlert" className="alert d-none small py-2 mb-2"></div>
                                                                <div className="row g-2 mb-2">
                                                                    <div className="col-md-4">
                                                                        <label className="form-label small text-muted mb-1">Provider</label>
                                                                        <select id="cfgMailProvider" className="form-select form-select-sm bg-dark text-white border-secondary" defaultValue="AUTO">
                                                                            <option value="AUTO">AUTO</option>
                                                                            <option value="BREVO">BREVO</option>
                                                                            <option value="SMTP">SMTP</option>
                                                                            <option value="SIMULATED">SIMULATED</option>
                                                                        </select>
                                                                    </div>
                                                                    <div className="col-md-4">
                                                                        <label className="form-label small text-muted mb-1">From Email</label>
                                                                        <input type="email" id="cfgMailFromAddr" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="noreply@..." />
                                                                    </div>
                                                                    <div className="col-md-4">
                                                                        <label className="form-label small text-muted mb-1">From Name</label>
                                                                        <input type="text" id="cfgMailFromName" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="Timetable Alerts" />
                                                                    </div>
                                                                    <div className="col-12">
                                                                        <label className="form-label small text-muted mb-1">Brevo API Key</label>
                                                                        <input type="password" id="cfgBrevoKey" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="xkeysib-..." />
                                                                    </div>
                                                                    <div className="col-md-6">
                                                                        <label className="form-label small text-muted mb-1">SMTP Host</label>
                                                                        <input type="text" id="cfgSmtpHost" className="form-control form-control-sm bg-dark text-white border-secondary" placeholder="smtp.gmail.com" />
                                                                    </div>
                                                                    <div className="col-md-3">
                                                                        <label className="form-label small text-muted mb-1">Port</label>
                                                                        <input type="number" id="cfgSmtpPort" className="form-control form-control-sm bg-dark text-white border-secondary" defaultValue="587" />
                                                                    </div>
                                                                    <div className="col-md-3 d-grid align-items-end">
                                                                        <button type="button" className="btn btn-sm btn-warning fw-bold text-dark" onClick={() => window.saveAdminEmailProviderConfig?.()}>Save</button>
                                                                    </div>
                                                                    <div className="col-md-6">
                                                                        <label className="form-label small text-muted mb-1">SMTP Username</label>
                                                                        <input type="text" id="cfgSmtpUser" className="form-control form-control-sm bg-dark text-white border-secondary" />
                                                                    </div>
                                                                    <div className="col-md-6">
                                                                        <label className="form-label small text-muted mb-1">SMTP Password / App Pass</label>
                                                                        <input type="password" id="cfgSmtpPass" className="form-control form-control-sm bg-dark text-white border-secondary" />
                                                                    </div>
                                                                </div>
                                                                <div className="input-group input-group-sm">
                                                                    <input type="email" id="cfgTestRecipient" className="form-control bg-dark text-white border-secondary" placeholder="Test email address..." />
                                                                    <button type="button" className="btn btn-outline-info" onClick={() => window.sendAdminTestEmail?.()}>Send Test</button>
                                                                </div>
                                                            </div>
                                                        )}
                                                    </div>
                                                    <div className="modal-footer border-secondary">
                                                        <button type="button" className="btn btn-secondary btn-sm" data-bs-dismiss="modal">Close</button>
                                                    </div>
                                                </div>
                                            </div>
                                        </div>

                                        {/* ===== Admin: Overall & Per-Class Quiz Access Control Modal ===== */}
                                        <div className="modal fade" id="adminQuizAccessModal" tabIndex="-1">
                                            <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
                                                <div className="modal-content bg-dark text-white border-secondary">
                                                    <div className="modal-header border-secondary">
                                                        <h5 className="modal-title fw-bold text-warning">
                                                            <i className="fa-solid fa-toggle-on me-2"></i> Quiz Access Control (Admin Overall &amp; Class Visibility)
                                                        </h5>
                                                        <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                    </div>
                                                    <div className="modal-body p-4">
                                                        <div id="adminQuizAccessAlert" className="alert d-none small py-2 mb-3"></div>

                                                        <div className="p-3 rounded border border-warning bg-secondary bg-opacity-10 mb-3">
                                                            <div className="d-flex flex-wrap justify-content-between align-items-center gap-3">
                                                                <div>
                                                                    <h6 className="fw-bold text-warning mb-1">
                                                                        <i className="fa-solid fa-globe me-2"></i>Overall Quiz Access (All Classes)
                                                                    </h6>
                                                                    <div className="small text-muted">
                                                                        Control Quiz visibility across all classes simultaneously, or override individual class settings.
                                                                    </div>
                                                                </div>
                                                                <div className="d-flex flex-wrap align-items-center gap-2">
                                                                    <span id="adminGlobalQuizBadge" className="badge bg-success px-3 py-2">Loading...</span>
                                                                    <div className="form-check form-switch m-0 px-2 py-1 rounded border border-secondary bg-dark d-flex align-items-center gap-2">
                                                                        <input className="form-check-input m-0" type="checkbox" role="switch" id="adminGlobalQuizSwitch" onChange={(e) => window.toggleGlobalQuizAccess?.(e.target.checked)} />
                                                                        <label className="form-check-label small fw-semibold text-white m-0" htmlFor="adminGlobalQuizSwitch" style={{ cursor: "pointer" }}>
                                                                            Global Lock
                                                                        </label>
                                                                    </div>
                                                                    <button type="button" className="btn btn-sm btn-success fw-semibold" onClick={() => window.setAllClassesQuizAccess?.(true)}>
                                                                        <i className="fa-solid fa-eye me-1"></i> Enable All Classes
                                                                    </button>
                                                                    <button type="button" className="btn btn-sm btn-danger fw-semibold" onClick={() => window.setAllClassesQuizAccess?.(false)}>
                                                                        <i className="fa-solid fa-eye-slash me-1"></i> Disable All Classes
                                                                    </button>
                                                                </div>
                                                            </div>
                                                        </div>

                                                        <div className="p-3 rounded border border-info bg-dark mb-3">
                                                            <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-2">
                                                                <h6 className="fw-bold text-info mb-0">
                                                                    <i className="fa-solid fa-filter me-2"></i>Enable / Disable Quiz for a Particular Class
                                                                </h6>
                                                                <span id="aqvStatusBadge" className="badge bg-secondary">Select Class</span>
                                                            </div>
                                                            <div className="row g-2 align-items-end">
                                                                <div className="col-md-2">
                                                                    <label className="form-label small text-muted mb-1">Department</label>
                                                                    <select id="aqvDeptSelect" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.onAdminQuizFilterChange?.()}></select>
                                                                </div>
                                                                <div className="col-md-2">
                                                                    <label className="form-label small text-muted mb-1">Year</label>
                                                                    <select id="aqvYearSelect" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.onAdminQuizFilterChange?.()}>
                                                                        <option value="I">I Year</option>
                                                                        <option value="II">II Year</option>
                                                                        <option value="III">III Year</option>
                                                                        <option value="IV">IV Year</option>
                                                                    </select>
                                                                </div>
                                                                <div className="col-md-3">
                                                                    <label className="form-label small text-muted mb-1">Class</label>
                                                                    <select id="aqvClassSelect" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.onAdminQuizFilterChange?.()}></select>
                                                                </div>
                                                                <div className="col-md-2">
                                                                    <label className="form-label small text-muted mb-1">Section</label>
                                                                    <select id="aqvSectionSelect" className="form-select form-select-sm bg-dark text-white border-secondary" onChange={() => window.onAdminQuizSectionChange?.()}></select>
                                                                </div>
                                                                <div className="col-md-3 d-flex gap-2">
                                                                    <button type="button" className="btn btn-sm btn-success flex-fill fw-semibold" onClick={() => window.setSelectedAdminClassQuizAccess?.(true)}>
                                                                        <i className="fa-solid fa-eye me-1"></i> Enable
                                                                    </button>
                                                                    <button type="button" className="btn btn-sm btn-danger flex-fill fw-semibold" onClick={() => window.setSelectedAdminClassQuizAccess?.(false)}>
                                                                        <i className="fa-solid fa-eye-slash me-1"></i> Disable
                                                                    </button>
                                                                </div>
                                                            </div>
                                                        </div>

                                                        <div className="table-responsive">
                                                            <table className="table table-dark table-striped table-hover align-middle small mb-0">
                                                                <thead>
                                                                    <tr>
                                                                        <th>Dept</th>
                                                                        <th>Year</th>
                                                                        <th>Class</th>
                                                                        <th>Section</th>
                                                                        <th>Class Quiz Setting</th>
                                                                        <th>Effective Student View</th>
                                                                        <th className="text-center">Action</th>
                                                                    </tr>
                                                                </thead>
                                                                <tbody id="adminQuizAccessTableBody">
                                                                    <tr><td colSpan={7} className="text-center text-muted py-3">Loading classes...</td></tr>
                                                                </tbody>
                                                            </table>
                                                        </div>
                                                    </div>
                                                </div>
                                            </div>
                                        </div>

                                        {/* ===== Shared: View Temporary Change Details Modal ===== */}
                                        <div className="modal fade" id="tempChangeDetailModal" tabIndex="-1" style={{ zIndex: 1085 }}>
                                            <div className="modal-dialog modal-dialog-centered">
                                                <div className="modal-content bg-dark text-white border-info">
                                                    <div className="modal-header border-secondary">
                                                        <h5 className="modal-title fw-bold text-info">
                                                            <i className="fa-solid fa-circle-info me-2"></i> Temporary Change Details
                                                        </h5>
                                                        <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                    </div>
                                                    <div className="modal-body p-3" id="tempChangeDetailBody"></div>
                                                    <div className="modal-footer border-secondary">
                                                        <button type="button" className="btn btn-secondary btn-sm" data-bs-dismiss="modal">Close</button>
                                                    </div>
                                                </div>
                                            </div>
                                        </div>

                                        {/* ===== Change Password Modal (Authenticated Users) ===== */}
                                        <div className="modal fade" id="changePasswordModal" tabIndex="-1">
                                            <div className="modal-dialog modal-dialog-centered">
                                                <div className="modal-content bg-dark text-white border-secondary">
                                                    <div className="modal-header border-secondary">
                                                        <h5 className="modal-title fw-bold text-warning"><i className="fa-solid fa-lock me-2"></i> Change Password</h5>
                                                        <button type="button" className="btn-close btn-close-white" data-bs-dismiss="modal"></button>
                                                    </div>
                                                    <div className="modal-body p-4">
                                                        <form id="changePasswordForm" onSubmit={(e) => { e.preventDefault(); window.handleChangePasswordSubmit && window.handleChangePasswordSubmit(e); }}>
                                                            <div className="mb-3">
                                                                <label className="form-label text-muted small">Current Password</label>
                                                                <div className="input-group">
                                                                    <input type="password" id="cpCurrentPassword" className="form-control bg-dark text-white border-secondary" required autoComplete="current-password" />
                                                                    <button type="button" className="btn btn-outline-secondary" aria-label="Show current password" aria-pressed="false"
                                                                        onClick={(event) => window.togglePasswordVisibility?.('cpCurrentPassword', event.currentTarget)}><i className="fa-solid fa-eye"></i></button>
                                                                </div>
                                                            </div>
                                                            <div className="mb-3">
                                                                <label className="form-label text-muted small">New Password</label>
                                                                <div className="input-group">
                                                                    <input type="password" id="cpNewPassword" className="form-control bg-dark text-white border-secondary" required autoComplete="new-password" />
                                                                    <button type="button" className="btn btn-outline-secondary" aria-label="Show new password" aria-pressed="false"
                                                                        onClick={(event) => window.togglePasswordVisibility?.('cpNewPassword', event.currentTarget)}><i className="fa-solid fa-eye"></i></button>
                                                                </div>
                                                            </div>
                                                            <div className="mb-3">
                                                                <label className="form-label text-muted small">Confirm New Password</label>
                                                                <div className="input-group">
                                                                    <input type="password" id="cpConfirmPassword" className="form-control bg-dark text-white border-secondary" required autoComplete="new-password" />
                                                                    <button type="button" className="btn btn-outline-secondary" aria-label="Show confirmation password" aria-pressed="false"
                                                                        onClick={(event) => window.togglePasswordVisibility?.('cpConfirmPassword', event.currentTarget)}><i className="fa-solid fa-eye"></i></button>
                                                                </div>
                                                            </div>
                                                            <div className="d-grid mt-4">
                                                                <button type="submit" className="btn btn-warning fw-bold">Update Password</button>
                                                            </div>
                                                        </form>
                                                    </div>
                                                </div>
                                            </div>
                                        </div>

                                    </>
                                    );
}
