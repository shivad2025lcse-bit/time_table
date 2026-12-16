// @vitest-environment jsdom
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { afterEach, describe, expect, it } from 'vitest';

afterEach(() => {
  document.body.innerHTML = '';
});

describe('Period Quick Assign conflict confirmation', () => {
  it('opens confirmation modal above popover when clicking a busy faculty, preserves old slot on decline, and assigns on confirm', async () => {
    document.body.innerHTML = `
      <div id="timetableBuilderModal" class="modal show">
        <div id="ttBuilderConflictAlert" class="d-none"></div>
        <table>
          <tbody id="ttBuilderGrid">
            <tr>
              <td>Tuesday</td>
              <td><input type="text" id="ttb_Tuesday_P2" value="AIML (Project), Ms.D.Mohana Priya, FF 03" /></td>
            </tr>
          </tbody>
        </table>
      </div>
    `;

    // Minimal localStorage + Bootstrap Modal shim in jsdom (Node 25 omits localStorage without --localstorage-file)
    const memStorage = new Map();
    const storageShim = {
      getItem: (k) => (memStorage.has(String(k)) ? memStorage.get(String(k)) : null),
      setItem: (k, v) => { memStorage.set(String(k), String(v)); },
      removeItem: (k) => { memStorage.delete(String(k)); },
      clear: () => { memStorage.clear(); },
      key: (i) => Array.from(memStorage.keys())[i] ?? null,
      get length() { return memStorage.size; },
    };
    Object.defineProperty(globalThis, 'localStorage', { value: storageShim, configurable: true, writable: true });
    Object.defineProperty(window, 'localStorage', { value: storageShim, configurable: true, writable: true });
    if (!globalThis.fetch) {
      globalThis.fetch = async () => ({ ok: false, json: async () => ({}) });
    }

    // Minimal Bootstrap Modal shim in jsdom
    window.bootstrap = {
      Modal: class {
        constructor(el) {
          this.el = el;
        }
        static getOrCreateInstance(el) {
          return new window.bootstrap.Modal(el);
        }
        show() {
          this.el.classList.add('show');
          const backdrop = document.createElement('div');
          backdrop.className = 'modal-backdrop';
          document.body.appendChild(backdrop);
          this.el.dispatchEvent(new Event('shown.bs.modal'));
        }
        hide() {
          this.el.classList.remove('show');
          document.querySelectorAll('.modal-backdrop').forEach((b) => b.remove());
          this.el.dispatchEvent(new Event('hidden.bs.modal'));
        }
      },
    };
    window.currentTimetableSection = 'II CSE B';
    window.currentTimetableSemester = '4';
    window.currentTimetableAcademicYear = '2026-2027';

    // Load real legacy script cleanly in jsdom window context
    const appJs = fs.readFileSync(path.resolve(__dirname, '../public/js/frontend_app.js'), 'utf8');
    vm.runInThisContext(appJs, { filename: 'frontend_app.js' });

    // Seed suggestion catalog after load with a busy faculty in II CSE A on Tuesday P2
    window._ttSuggestionCatalog = {
      subjects: [{ label: 'AIML (Project)', dept: 'CSE', semester: '4', faculty: 'Ms.D.Mohana Priya', venue: 'FF 03' }],
      staff: [
        { label: 'Mr.R.Giridharan', dept: 'CSE', subjectHandling: 'JAVA (Practical)' },
        { label: 'Ms.D.Mohana Priya', dept: 'CSE', subjectHandling: 'AIML (Project)' },
      ],
      venues: [{ label: 'FF 03', type: 'Classroom' }],
      departments: [{ code: 'CSE', name: 'CSE' }],
      sections: [],
      assignments: [
        {
          day: 'Tuesday',
          slotNumber: 2,
          sectionName: 'II CSE A',
          subjectName: 'JAVA (Practical)',
          venue: 'FS Lab',
          semester: 4,
          academicYear: '2026-2027',
          teacherDisplayName: 'Mr.R.Giridharan',
          teacherName: 'Mr.R.Giridharan',
        },
      ],
      loadedAt: Date.now(),
      dirty: false,
    };
    window.apiFetch = async () => ({ ok: false });

    const inputEl = document.getElementById('ttb_Tuesday_P2');
    inputEl.dispatchEvent(new FocusEvent('focusin', { bubbles: true }));
    await new Promise((r) => setTimeout(r, 20));

    // Switch Quick Assign to Step 2 (Staff)
    const staffTab = document.querySelector('[data-tt-step="staff"]');
    expect(staffTab).not.toBeNull();
    staffTab.click();

    const busyBtn = document.querySelector('[data-tt-pick="staff"][data-val="Mr.R.Giridharan"]');
    expect(busyBtn).not.toBeNull();
    expect(busyBtn.textContent).toContain('Already in II CSE A');

    // 1. Click busy faculty -> confirmation modal appears above popover; Decline keeps old value unchanged
    busyBtn.click();
    await new Promise((r) => setTimeout(r, 20));
    let modal = document.getElementById('facultyConflictConfirmModal');
    expect(modal).not.toBeNull();
    expect(Number(modal.style.zIndex)).toBeGreaterThan(2055);
    expect(modal.textContent).toContain('Yes, Assign from II CSE A to II CSE B');

    document.getElementById('fcConfirmCancelBtn').click();
    window.bootstrap.Modal.getOrCreateInstance(modal).hide();
    await new Promise((r) => setTimeout(r, 70));
    expect(inputEl.value).toBe('AIML (Project), Ms.D.Mohana Priya, FF 03');

    // 2. Click busy faculty again and Confirm Reassign -> updates cell, advances to venue, stores resolution
    document.querySelector('[data-tt-pick="staff"][data-val="Mr.R.Giridharan"]').click();
    await new Promise((r) => setTimeout(r, 20));
    modal = document.getElementById('facultyConflictConfirmModal');
    expect(modal).not.toBeNull();
    document.getElementById('fcConfirmReassignBtn').click();
    await new Promise((r) => setTimeout(r, 70));

    expect(inputEl.value).toBe('AIML (Project), Mr.R.Giridharan, FF 03');
    expect(window._smartTtState.staff).toBe('Mr.R.Giridharan');
    expect(window._smartTtState.step).toBe('venue');
    expect(window._ttConfirmedConflictResolutions.size).toBe(1);
    const savedRes = Array.from(window._ttConfirmedConflictResolutions.values())[0];
    expect(savedRes.mode).toBe('reassign');
    expect(savedRes.fromSection).toBe('II CSE A');
    expect(savedRes.teacherName).toBe('Mr.R.Giridharan');
  });
});
