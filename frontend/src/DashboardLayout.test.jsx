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

  it('renders every admin sidebar module action', () => {
    const { container } = renderRoute('/admin');
    const labels = [...container.querySelectorAll('aside nav .sidebar-nav-link')]
      .map((button) => button.textContent.trim());

    expect(labels.slice(0, 11)).toEqual([
      'Add Students',
      'Announcements',
      'Manage Class Advisors',
      'Manage Roster',
      'Notifications',
      'View Faculty Details',
      'Coverage History',
      'View Faculty Timetable',
      'Upload & Assign Class TT',
      'View Student Timetable',
      'Email Alerts (OTP)',
    ]);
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

  it('renders Coverage History controls in Admin and Faculty views and hides from Student view', () => {
    const adminView = renderRoute('/admin');
    expect(adminView.container.querySelector('#adminCoverageHistoryNavBtn')).not.toBeNull();
    expect(adminView.container.querySelector('#adminCoverageHistoryCard')).not.toBeNull();
    expect(adminView.container.querySelector('#facultyCoverageHistoryModal')).not.toBeNull();
    expect(adminView.container.querySelector('#covHistFacultyFilter')).not.toBeNull();
    cleanup();

    const facultyView = renderRoute('/faculty');
    expect(facultyView.container.querySelector('#facultyCoverageHistoryNavBtn')).not.toBeNull();
    expect(facultyView.container.querySelector('#facultyCoverageHistoryModal')).not.toBeNull();
    expect(facultyView.container.querySelector('#covHistFacultyFilter')).toBeNull();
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
});
