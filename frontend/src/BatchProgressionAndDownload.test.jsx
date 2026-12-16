// @vitest-environment jsdom
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { afterEach, describe, expect, it } from 'vitest';

afterEach(() => {
  document.body.innerHTML = '';
});

function loadFrontendWithMocks() {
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
  globalThis.fetch = async () => ({ ok: false, json: async () => ({}) });

  if (!window.__batchTestLoaded) {
    const appJs = fs.readFileSync(path.resolve(__dirname, '../public/js/frontend_app.js'), 'utf8');
    vm.runInThisContext(appJs, { filename: 'frontend_app.js' });
    window.__batchTestLoaded = true;
  }
}

describe('Batch academic year progression and lateral entry alignment', () => {
  it('displays progressing academic years 2026-2027..2029-2030 across Sem 1, 3, 5, 7 in PDF/PNG model and Excel export', () => {
    document.body.innerHTML = `
      <div id="ttTitleHeader">I CSE A</div>
      <div id="ayTextHeader">2026-2027</div>
    `;
    loadFrontendWithMocks();

    window.currentUserRole = 'STUDENT';
    window.currentSection = 'I CSE A';
    window.currentStudentBatchStartYear = 2026;
    window.currentTimetableEntriesLoaded = true;
    window.currentTimetableEntries = [];

    let capturedSheets = [];
    window.XLSX = {
      utils: {
        aoa_to_sheet: (aoa) => ({ _aoa: aoa }),
        book_new: () => ({ sheets: [] }),
        book_append_sheet: (wb, ws, name) => {
          wb.sheets.push({ ws, name });
          capturedSheets = ws._aoa;
        },
      },
      writeFile: () => {},
    };

    const cases = [
      { sem: 1, ay: '2026-2027', expectedHeader: 'Batch : 2026 - 2030 :: I Year / I Semester [Academic Year: 2026 - 2027]' },
      { sem: 3, ay: '2027-2028', expectedHeader: 'Batch : 2026 - 2030 :: II Year / III Semester [Academic Year: 2027 - 2028]' },
      { sem: 5, ay: '2028-2029', expectedHeader: 'Batch : 2026 - 2030 :: III Year / V Semester [Academic Year: 2028 - 2029]' },
      { sem: 7, ay: '2029-2030', expectedHeader: 'Batch : 2026 - 2030 :: IV Year / VII Semester [Academic Year: 2029 - 2030]' },
    ];

    for (const tc of cases) {
      window.currentStudentSemester = tc.sem;
      window.currentStudentAcademicYear = tc.ay;

      const model = window._buildLiveClassTimetableExportData();
      expect(model.batchLine).toBe(tc.expectedHeader);
      expect(model.fileBase).toContain(`AY_${tc.ay}`);

      capturedSheets = [];
      window.downloadTimetableExcel();
      const flatText = capturedSheets.map((r) => r.join(' | ')).join('\n');
      expect(flatText).toContain(tc.expectedHeader);
    }
  });

  it('aligns lateral entry student in enrollment form against existing class students', () => {
    document.body.innerHTML = `
      <form id="addStudentForm">
        <input id="rsDept" value="CSE" />
        <input id="rsCourse" value="BTECH-CSE" />
        <input id="rsSection" value="II CSE C" />
        <input id="rsSemester" value="1" />
        <select id="rsEntryType">
          <option value="REGULAR">Regular</option>
          <option value="LATERAL_ENTRY" selected>Lateral Entry (Direct 2nd Year)</option>
        </select>
        <input id="rsEnrollmentDate" value="2026-12-16" />
        <div id="rsBatchPreview"></div>
      </form>
    `;
    loadFrontendWithMocks();

    window.studentsRoster = [
      { section: { sectionName: 'II CSE C' }, semester: 4, batchStartYear: 2025, academicYear: '2026-2027' },
    ];
    const meta = window.syncStudentEnrollmentFormCohort('rs', 'entryType');
    expect(meta.entryType).toBe('LATERAL_ENTRY');
    expect(meta.semester).toBe(4);
    expect(meta.batchStartYear).toBe(2025);
    expect(meta.academicYear).toBe('2026-2027');
    expect(document.getElementById('rsSemester').value).toBe('4');
    expect(document.getElementById('rsBatchPreview').textContent).toContain('Batch 2025-2029');
    expect(document.getElementById('rsBatchPreview').textContent).toContain('AY 2026-2027');
  });
});
