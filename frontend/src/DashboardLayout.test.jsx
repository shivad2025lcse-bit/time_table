// @vitest-environment jsdom
import { act, cleanup, fireEvent, render } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter } from 'react-router-dom';
import DashboardLayout from './DashboardLayout.jsx';

function renderRoute(path) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <DashboardLayout />
    </MemoryRouter>,
  );
}

afterEach(() => {
  cleanup();
  window.__seceLegacyScriptsLoaded = false;
  vi.unstubAllGlobals();
});

describe('DashboardLayout login and admin navigation', () => {
  it('renders login choices for all three account roles', () => {
    const { container } = renderRoute('/login');
    const roleHeadings = [...container.querySelectorAll('.login-role-card h3')]
      .map((heading) => heading.textContent);

    expect(roleHeadings).toEqual([
      'Student Login',
      'Faculty Login',
      'Admin Login',
    ]);
  });

  it('opens the admin login form and rejects missing credentials without a request', async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal('fetch', fetchMock);
    const { container } = renderRoute('/login');
    const openLoginForm = vi.spyOn(window, 'openLoginForm');
    fireEvent.click(container.querySelector('.login-role-card.admin'));

    expect(openLoginForm).toHaveBeenCalledWith('ADMIN');
    expect(container.querySelector('#loginTitle').innerText).toBe('Admin Login');
    expect(container.querySelector('#selectedLoginRole').value).toBe('ADMIN');

    await act(async () => {
      await window.handleRoleLogin({ preventDefault: vi.fn() });
    });

    expect(container.querySelector('#loginErrorBanner').textContent)
      .toBe('Please enter your username and password.');
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('renders every admin sidebar module action in alphabetical order', () => {
    const { container } = renderRoute('/admin');
    const labels = [...container.querySelectorAll('aside nav .sidebar-nav-link')]
      .map((button) => button.textContent.trim());

    expect(labels).toEqual([
      'Academic Calendar',
      'Announcements',
      'Approve Faculty Leaves 0',
      'Email Alerts (OTP)',
      'Manage Class Advisors',
      'Manage Roster',
      'Notifications',
      'Publish Files to Students',
      'Quiz Access Control',
      'View Faculty Details',
      'View Faculty Timetable',
      'View Student Timetable',
    ]);
  });

  it('renders faculty and student sidebar actions in alphabetical order without losing any option', () => {
    const fac = renderRoute('/faculty');
    const facLabels = [...fac.container.querySelectorAll('aside nav .sidebar-nav-link')]
      .map((button) => button.textContent.trim());
    expect(facLabels).toEqual([
      'Academic Calendar',
      'Add Students',
      'Announcements',
      'Assign Task',
      'Availability / Sub',
      'Class Advisor View',
      'Class Timetable (View, Edit & OCR)',
      'Classes',
      'Coverage History',
      'Email Alerts (OTP)',
      'Leave / Sub Form',
      'Manage Quizzes',
      'Notifications',
      'Publish Files to Students',
      'Timetable',
    ]);
    fac.unmount();

    const stu = renderRoute('/student');
    const stuLabels = [...stu.container.querySelectorAll('aside nav .sidebar-nav-link:not(.text-danger)')]
      .map((button) => button.textContent.trim());
    expect(stuLabels).toEqual([
      'Academic Calendar',
      'Email Alerts (OTP)',
      'Faculty & Class Files / Notices',
      'My Class Tasks',
      'Period Notifications',
      'Quiz History',
      'Take Quiz',
      'Timetable',
    ]);
  });

  it('opens the same class timetable and OCR flow for Admin and Faculty', () => {
    for (const route of ['/admin', '/faculty']) {
      const { container, unmount } = renderRoute(route);
      const classTimetableAction = route === '/admin'
        ? container.querySelector('#adminControlPanelContainer [data-bs-target="#adminViewEditTimetableModal"]')
        : [...container.querySelectorAll('aside nav .sidebar-nav-link')]
            .find((button) => button.textContent.includes('Class Timetable (View, Edit & OCR)'));

      expect(classTimetableAction).not.toBeNull();
      expect(classTimetableAction).not.toBeUndefined();
      expect(classTimetableAction.getAttribute('data-bs-target')).toBe('#adminViewEditTimetableModal');
      if (route === '/admin') {
        expect([...container.querySelectorAll('aside nav .sidebar-nav-link')]
          .some((button) => button.textContent.includes('Class Timetable'))).toBe(false);
      }
      const uploadInput = container.querySelector('#avtOcrFileInput');
      const selectionForm = container.querySelector('#adminViewEditTimetableForm');
      const openEditorButton = selectionForm.querySelector('button[type="submit"]');
      expect(uploadInput.getAttribute('accept'))
        .toBe('.pdf,.png,.jpg,.jpeg,.webp');
      expect(selectionForm.contains(uploadInput)).toBe(true);
      expect(uploadInput.compareDocumentPosition(openEditorButton) & 4).toBe(4);
      expect(container.querySelector('#avtOcrStatus')).not.toBeNull();
      expect([...container.querySelectorAll('aside nav .sidebar-nav-link')]
        .some((button) => button.textContent.includes('Upload & Assign Class TT'))).toBe(false);
      unmount();
    }
  });

  it('offers PDF/image upload in the Admin faculty timetable editor', () => {
    const { container } = renderRoute('/admin');
    const modal = container.querySelector('#adminFacultyTimetableModal');
    const uploadInput = modal.querySelector('#adminFacTtUploadInput');

    expect(uploadInput).not.toBeNull();
    expect(uploadInput.getAttribute('accept')).toBe('.pdf,.png,.jpg,.jpeg,.webp');
    expect(modal.querySelector('#adminFacTtUploadStatus')).not.toBeNull();
    expect(modal.querySelector('#adminFacTtUploadPreviewImg')).not.toBeNull();
    expect(modal.textContent).toContain('update both Faculty and Student/Class timetables');
  });

  it('restricts Add and Edit Student Register Number inputs to 12 integer digits', () => {
    const { container } = renderRoute('/admin');
    for (const id of ['msRegNo', 'rsRegNo', 'esRegNo']) {
      const input = container.querySelector(`#${id}`);
      expect(input).not.toBeNull();
      expect(input.getAttribute('maxlength')).toBe('12');
      expect(input.getAttribute('pattern')).toBe('\\d{12}');
      expect(input.getAttribute('inputmode')).toBe('numeric');
      fireEvent.input(input, { target: { value: '7181abc2423000199' } });
      expect(input.value).toBe('718124230001');
    }
  });

  it('wires editStudentForm noValidate submit and Register/Roll headers cleanly', async () => {
    const submitSpy = vi.fn();
    window.submitEditStudentForm = submitSpy;
    const { container } = renderRoute('/admin');

    const form = container.querySelector('#editStudentForm');
    expect(form).not.toBeNull();
    expect(form.hasAttribute('novalidate')).toBe(true);

    fireEvent.submit(form);
    expect(submitSpy).toHaveBeenCalledTimes(1);

    const rosterHeaders = [...container.querySelectorAll('#manageRosterModal thead th')]
      .map((th) => th.textContent.trim());
    expect(rosterHeaders.slice(0, 3)).toEqual(['Register Number', 'Roll Number', 'Name']);

    const recentHeaders = [...container.querySelectorAll('#manageStudentsModal thead th')];
    expect(recentHeaders.slice(1, 4).map((th) => th.textContent.trim()))
      .toEqual(['Register Number', 'Roll Number', 'Name']);
    expect(recentHeaders[recentHeaders.length - 1].style.position).toBe('sticky');
  });

  it('renders Leave / Substitution Form controls only in Faculty View', () => {
    const facultyView = renderRoute('/faculty');
    expect(facultyView.container.querySelector('#facultyLeaveSubFormNavBtn')).not.toBeNull();
    expect(facultyView.container.querySelector('#facultyLeaveSubFormModal')).not.toBeNull();
    expect(facultyView.container.querySelector('#downloadSubFormPngBtn')).not.toBeNull();
    expect(facultyView.container.querySelector('#downloadSubFormPdfBtn')).not.toBeNull();
    expect(facultyView.container.querySelector('#openSubFormFromModalBtn')).not.toBeNull();
    expect(facultyView.container.querySelector('#openSubFormFromLeaveTabBtn')).not.toBeNull();
    cleanup();

    for (const route of ['/admin', '/student']) {
      const otherView = renderRoute(route);
      expect(otherView.container.querySelector('#facultyLeaveSubFormNavBtn')).toBeNull();
      expect(otherView.container.querySelector('#facultyLeaveSubFormModal')).toBeNull();
      cleanup();
    }
  });

  it('shows faculty credential entry for Class Advisor View only in Faculty View', () => {
    const { container } = renderRoute('/faculty');
    const entryButton = [...container.querySelectorAll('button')]
      .find((button) => button.textContent.includes('Class Advisor View'));
    const loginModal = container.querySelector('#classAdvisorLoginModal');

    expect(entryButton).not.toBeNull();
    expect(loginModal.querySelector('#advisorLoginUsername').getAttribute('autocomplete')).toBe('username');
    expect(loginModal.querySelector('#advisorLoginPassword').getAttribute('type')).toBe('password');
    expect(loginModal.textContent).toContain('Faculty Username');
    expect(loginModal.textContent).toContain('Faculty Password');
    expect(loginModal.textContent).toContain('Tutor');
    expect(loginModal.textContent).not.toContain('separate Class Advisor credentials');
    cleanup();

    for (const route of ['/admin', '/student']) {
      const otherView = renderRoute(route);
      expect([...otherView.container.querySelectorAll('button')]
        .some((button) => button.textContent.includes('Class Advisor View'))).toBe(false);
      expect(otherView.container.querySelector('#classAdvisorLoginModal')).toBeNull();
      cleanup();
    }
  });

  it('renders Coverage History controls in Admin and Faculty views and hides from Student view', () => {
    const adminView = renderRoute('/admin');
    expect(adminView.container.querySelector('#adminCoverageHistoryNavBtn')).toBeNull();
    expect(adminView.container.querySelector('#adminCoverageHistoryCard')).not.toBeNull();
    expect(adminView.container.querySelector('#facultyCoverageHistoryModal')).not.toBeNull();
    expect(adminView.container.querySelector('#covHistFacultyFilter')).not.toBeNull();
    expect(adminView.container.querySelector('#covHistClassFilter option[value="ALL"]').textContent).toBe('All Classes');
    expect(adminView.container.querySelector('#covHistRoleFilter option[value="OWN_HANDLED"]').textContent).toContain('Own Scheduled Periods');
    expect(adminView.container.querySelector('#covHistRoleFilter option[value="CLASS_WISE"]').textContent).toContain('Year / Dept / Section');
    expect([...adminView.container.querySelectorAll('#coverageHistorySummaryTable thead th')].map((th) => th.textContent.trim()))
      .toEqual(['Faculty ID', 'Faculty Name & Handling Subjects', 'Classes / Year / Sem', 'Department', 'Own Periods', 'Sub Covered', 'Total Covered', 'Absent / Leave (Not Counted)', 'Action']);
    expect([...adminView.container.querySelectorAll('#coverageHistoryClassSummaryTable thead th')].map((th) => th.textContent.trim()))
      .toEqual(['Faculty', 'Year / Class & Sem', 'Department', 'Section', 'Subjects Covered', 'Own', 'Sub', 'Total Periods Covered']);
    expect(adminView.container.querySelector('#covHistDownloadPdfBtn')).not.toBeNull();
    expect(adminView.container.querySelector('#covHistDownloadExcelBtn')).not.toBeNull();
    expect(adminView.container.querySelector('#covHistDateFilter')).not.toBeNull();
    expect(adminView.container.querySelector('label[for="covHistDateFilter"]').textContent).toBe('From Date');
    expect(adminView.container.querySelector('#covHistToDateFilter')).not.toBeNull();
    expect(adminView.container.querySelector('label[for="covHistToDateFilter"]').textContent).toBe('To Date');
    expect(adminView.container.querySelector('#covHistClearDateRangeBtn')).not.toBeNull();
    expect(adminView.container.querySelector('#covHistYearSummaryStrip')).not.toBeNull();
    expect(adminView.container.querySelector('#covHistToggleClassBreakdownBtn')).not.toBeNull();
    cleanup();

    const facultyView = renderRoute('/faculty');
    expect(facultyView.container.querySelector('#facultyCoverageHistoryNavBtn')).not.toBeNull();
    expect(facultyView.container.querySelector('#facultyCoverageHistoryModal')).not.toBeNull();
    expect(facultyView.container.querySelector('#covHistFacultyFilter')).toBeNull();
    expect(facultyView.container.querySelector('#covHistClassFilter option[value="ALL"]').textContent).toBe('All Classes');
    expect(facultyView.container.querySelector('#covHistRoleFilter option[value="OWN_HANDLED"]').textContent).toContain('My Own Periods Covered');
    expect(facultyView.container.querySelector('#covHistRoleFilter option[value="CLASS_WISE"]').textContent).toContain('Year / Dept / Section');
    expect([...facultyView.container.querySelectorAll('#coverageHistorySummaryTable thead th')].map((th) => th.textContent.trim()))
      .toEqual(['Faculty ID', 'Faculty Name & Handling Subjects', 'Classes / Year / Sem', 'Department', 'Own Periods', 'Sub Covered', 'Total Covered', 'Absent / Leave (Not Counted)']);
    expect([...facultyView.container.querySelectorAll('#coverageHistoryClassSummaryTable thead th')].map((th) => th.textContent.trim()))
      .toEqual(['Faculty', 'Year / Class & Sem', 'Department', 'Section', 'Subjects Covered', 'Own', 'Sub', 'Total Periods Covered']);
    expect(facultyView.container.querySelector('#covHistDownloadPdfBtn')).not.toBeNull();
    expect(facultyView.container.querySelector('#covHistDownloadExcelBtn')).not.toBeNull();
    expect(facultyView.container.querySelector('#covHistDateFilter')).not.toBeNull();
    expect(facultyView.container.querySelector('label[for="covHistDateFilter"]').textContent).toBe('From Date');
    expect(facultyView.container.querySelector('#covHistToDateFilter')).not.toBeNull();
    expect(facultyView.container.querySelector('label[for="covHistToDateFilter"]').textContent).toBe('To Date');
    expect(facultyView.container.querySelector('#covHistClearDateRangeBtn')).not.toBeNull();
    expect(facultyView.container.querySelector('#covHistYearSummaryStrip')).not.toBeNull();
    expect(facultyView.container.querySelector('#covHistYearBadgesContainer')).not.toBeNull();
    expect(facultyView.container.querySelector('#covHistCategoryFilter')).not.toBeNull();
    expect(facultyView.container.querySelector('#covHistCategoryFilter option[value="NORMAL"]').textContent).toBe('Normal Class');
    expect(facultyView.container.querySelector('#covHistCategoryFilter option[value="LAB"]').textContent).toBe('Lab');
    expect(facultyView.container.querySelector('#covHistCategoryFilter option[value="PROJECT"]').textContent).toBe('Project');
    expect(facultyView.container.querySelector('#covHistCategoryStrip')).not.toBeNull();
    expect(facultyView.container.querySelector('#covHistCategoryBadgesContainer')).not.toBeNull();
    expect(facultyView.container.querySelector('#covHistToggleClassBreakdownBtn')).not.toBeNull();
    cleanup();

    const studentView = renderRoute('/student');
    expect(studentView.container.querySelector('#adminCoverageHistoryNavBtn')).toBeNull();
    expect(studentView.container.querySelector('#facultyCoverageHistoryNavBtn')).toBeNull();
    expect(studentView.container.querySelector('#facultyCoverageHistoryModal')).toBeNull();
  });

  it('renders Class Advisor (1) and Tutor 1/2 selects inside Manage Class Advisors modal', () => {
    const { container } = renderRoute('/admin');
    const modal = container.querySelector('#manageClassAdvisorsModal');
    expect(modal).not.toBeNull();
    expect(modal.querySelector('#advisorSelectClass')).not.toBeNull();
    expect(modal.querySelector('#advisorSelectFaculty')).not.toBeNull();
    expect(modal.querySelector('#advisorSelectTutor1')).not.toBeNull();
    expect(modal.querySelector('#advisorSelectTutor2')).not.toBeNull();
    const headers = [...modal.querySelectorAll('thead th')].map((th) => th.textContent.trim());
    expect(headers).toEqual(['Assigned Class', 'Class Advisor (1)', 'Tutor 1', 'Tutor 2', 'Action']);
  });

  it('shows only Student and Faculty roles in the Admin User Credentials modal', () => {
    const { container } = renderRoute('/admin');
    const modal = container.querySelector('#viewCredentialsModal');
    const roles = [...modal.querySelectorAll('#credTabs .nav-link')]
      .map((tab) => tab.textContent.trim());

    expect(roles).toEqual(['Students', 'Faculty']);
    expect(modal.querySelector('#credentialsTableBody')).not.toBeNull();
  });

  it('renders Approve Faculty Leaves option and modal only in Admin View', () => {
    const adminView = renderRoute('/admin');
    expect(adminView.container.querySelector('#adminApproveLeavesNavBtn')).not.toBeNull();
    expect(adminView.container.querySelector('#adminLeaveApprovalModal')).not.toBeNull();
    expect(adminView.container.querySelector('#adminLeaveApprovalTable')).not.toBeNull();
    expect(adminView.container.querySelector('#adminLeaveApprovalStatusFilter')).not.toBeNull();
    cleanup();

    for (const route of ['/faculty', '/student']) {
      const otherView = renderRoute(route);
      expect(otherView.container.querySelector('#adminApproveLeavesNavBtn')).toBeNull();
      expect(otherView.container.querySelector('#adminLeaveApprovalModal')).toBeNull();
      cleanup();
    }
  });

  it('renders Reset / Clear Coverage History panel with Faculty ID/Name, Date range, and Select All only in Admin View', () => {
    const adminView = renderRoute('/admin');
    expect(adminView.container.querySelector('#adminToggleResetCovHistBtn')).not.toBeNull();
    expect(adminView.container.querySelector('#adminResetCoverageHistoryPanel')).not.toBeNull();
    expect(adminView.container.querySelector('#covHistResetFacultySelect')).not.toBeNull();
    expect(adminView.container.querySelector('#covHistResetFromDate')).not.toBeNull();
    expect(adminView.container.querySelector('#covHistResetToDate')).not.toBeNull();
    expect(adminView.container.querySelector('#adminResetCovHistExecuteBtn')).not.toBeNull();
    expect(adminView.container.querySelector('#adminResetAllCovHistBtn')).not.toBeNull();
    cleanup();

    const facultyView = renderRoute('/faculty');
    expect(facultyView.container.querySelector('#adminToggleResetCovHistBtn')).toBeNull();
    expect(facultyView.container.querySelector('#adminResetCoverageHistoryPanel')).toBeNull();
    expect(facultyView.container.querySelector('#covHistResetFacultySelect')).toBeNull();
    cleanup();

    const studentView = renderRoute('/student');
    expect(studentView.container.querySelector('#adminToggleResetCovHistBtn')).toBeNull();
    expect(studentView.container.querySelector('#adminResetCoverageHistoryPanel')).toBeNull();
  });

  it('renders Academic Calendar upload controls only in Admin View and read-only calendar viewer for Faculty & Students', () => {
    const adminView = renderRoute('/admin');
    expect(adminView.container.querySelector('#adminAcademicCalendarNavBtn')).not.toBeNull();
    expect(adminView.container.querySelector('#adminAcademicCalendarCard')).toBeNull();
    const ctrlText = adminView.container.querySelector('#adminControlPanelContainer')?.textContent || '';
    expect(ctrlText).not.toContain('Faculty Details');
    expect(ctrlText).not.toContain('Sections & Students');
    expect(ctrlText).not.toContain('Academic Calendar');
    const ctrlGrid = adminView.container.querySelector('#adminControlPanelContainer .row');
    expect(ctrlGrid.classList.contains('row-cols-lg-3')).toBe(true);
    const ctrlCardTitles = [...adminView.container.querySelectorAll('#adminControlPanelContainer .card h5')]
      .map((el) => el.textContent.trim());
    expect(ctrlCardTitles).toEqual([
      'Add Students',
      'Class Timetable',
      'Coverage History',
      'Manage Classes',
      'Manage Faculty',
      'Manage Subjects',
      'Manage Venues',
      'View Sections',
      'View Usernames / Passwords',
    ]);
    expect(adminView.container.querySelector('#adminViewFacultyModal')).not.toBeNull();
    expect(adminView.container.querySelector('#adminFacultyDetailsModal')).not.toBeNull();
    expect(adminView.container.querySelector('#manageRosterModal')).not.toBeNull();
    expect(adminView.container.querySelector('#academicCalendarModal')).not.toBeNull();
    expect(adminView.container.querySelector('#adminAcademicCalendarUploadPanel')).not.toBeNull();
    expect(adminView.container.querySelector('#acadCalFileInput')).not.toBeNull();
    expect(adminView.container.querySelector('#acadCalReextractBtn')).not.toBeNull();
    expect(adminView.container.querySelector('#adminCalendarPlanChangePanel')).not.toBeNull();
    expect(adminView.container.querySelector('#adminPlanCancelLeaveBtn')).not.toBeNull();
    expect(adminView.container.querySelector('#adminPlanExtendLeaveBtn')).not.toBeNull();
    expect(adminView.container.querySelector('#acadCalHolidayYearsSelect')).not.toBeNull();
    expect(adminView.container.querySelector('#academicCalendarUploadStatus')).not.toBeNull();
    expect(adminView.container.querySelector('#acadCalDefaultRuleBanner')).not.toBeNull();
    expect(adminView.container.querySelector('#acadCalFirstThirdSatCheck')).toBeNull();
    expect(adminView.container.querySelector('#covHistAcademicCalendarBanner')).not.toBeNull();
    expect(adminView.container.querySelector('#covHistUseAssignedTtCheck').checked).toBe(true);
    expect(adminView.container.querySelector('#covHistShowExcludedCheck')).not.toBeNull();
    cleanup();

    const facultyView = renderRoute('/faculty');
    const facultyCalendarLinks = facultyView.container.querySelectorAll('#facultyAcademicCalendarNavBtn');
    expect(facultyCalendarLinks).toHaveLength(1);
    expect(facultyCalendarLinks[0].querySelector('i').classList.contains('text-info')).toBe(true);
    expect(facultyCalendarLinks[0].querySelector('i').classList.contains('text-warning')).toBe(false);
    expect(facultyView.container.querySelector('#academicCalendarModal')).not.toBeNull();
    expect(facultyView.container.querySelector('#adminAcademicCalendarUploadPanel')).toBeNull();
    expect(facultyView.container.querySelector('#adminCalendarPlanChangePanel')).toBeNull();
    expect(facultyView.container.querySelector('#acadCalFileInput')).toBeNull();
    cleanup();

    const studentView = renderRoute('/student');
    expect(studentView.container.querySelector('#studentAcademicCalendarNavBtn')).not.toBeNull();
    expect(studentView.container.querySelector('#academicCalendarModal')).not.toBeNull();
    expect(studentView.container.querySelector('#adminAcademicCalendarUploadPanel')).toBeNull();
    expect(studentView.container.querySelector('#adminCalendarPlanChangePanel')).toBeNull();
    expect(studentView.container.querySelector('#acadCalFileInput')).toBeNull();
  });

  it('renders Dept, Class, Year, and Section filters in Manage Students Roster modal', () => {
    const adminView = renderRoute('/admin');
    expect(adminView.container.querySelector('#rosterFilterDept')).not.toBeNull();
    expect(adminView.container.querySelector('#rosterFilterClass')).not.toBeNull();
    expect(adminView.container.querySelector('#rosterFilterYear')).not.toBeNull();
    expect(adminView.container.querySelector('#rosterFilterSection')).not.toBeNull();
    expect(adminView.container.querySelector('#rosterFilterClearBtn')).not.toBeNull();
  });

  it('expands Download TT dropdown container without fixed narrow w-100 width and preserves all export items across roles', () => {
    const studentView = renderRoute('/student');
    const studentMenu = studentView.container.querySelector('#studentDownloadTtWrap .download-tt-menu');
    expect(studentMenu).not.toBeNull();
    expect(studentMenu.classList.contains('w-100')).toBe(false);
    expect([...studentMenu.querySelectorAll('.dropdown-item')].map((el) => el.textContent.trim())).toEqual([
      'PNG Image',
      'Excel Spreadsheet (.xlsx)',
      'CSV Spreadsheet',
      'Print / PDF',
    ]);
    cleanup();

    const adminView = renderRoute('/admin');
    const adminMenu = adminView.container.querySelector('#sidebarDownloadTtWrap .download-tt-menu');
    expect(adminMenu).not.toBeNull();
    expect(adminMenu.classList.contains('w-100')).toBe(false);
    expect([...adminMenu.querySelectorAll('.dropdown-item')].map((el) => el.textContent.trim())).toEqual([
      'PNG Image',
      'Excel Spreadsheet (.xlsx)',
      'CSV Spreadsheet',
      'Print / PDF',
    ]);
  });

  it('renders Interchange Period tab inside Availability modal for faculty and admin enforcing present/future date selection', () => {
    const facView = renderRoute('/faculty');
    expect(facView.container.querySelector('#periodInterchangeTabBtn')).not.toBeNull();
    expect(facView.container.querySelector('#tabPeriodInterchange')).not.toBeNull();
    const dateInput = facView.container.querySelector('#interchangeDateInput');
    expect(dateInput).not.toBeNull();
    const now = new Date();
    const todayIso = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
    expect(dateInput.getAttribute('min')).toBe(todayIso);
    expect(facView.container.querySelector('#interchangeMyPeriodSelect')).not.toBeNull();
    expect(facView.container.querySelector('#interchangeTargetSlotSelect')).not.toBeNull();
    expect(facView.container.querySelector('#interchangeIncomingList')).not.toBeNull();
    expect(facView.container.querySelector('#interchangeOutgoingList')).not.toBeNull();
    cleanup();

    const stuView = renderRoute('/student');
    expect(stuView.container.querySelector('#periodInterchangeTabBtn')).toBeNull();
    expect(stuView.container.querySelector('#tabPeriodInterchange')).toBeNull();
  });

  it('scrolls the announcement marquee right-to-left so notification text reads naturally forward', () => {
    const facView = renderRoute('/faculty');
    const container = facView.container.querySelector('#announcementTickerContainer');
    const marquee = facView.container.querySelector('#announcementMarquee');
    expect(container).not.toBeNull();
    expect(marquee).not.toBeNull();
    expect(container.classList.contains('marquee-rtl-container')).toBe(true);
    expect(marquee.classList.contains('marquee-rtl-content')).toBe(true);
    expect(marquee.classList.contains('marquee-l2r-content')).toBe(false);
  });
});
