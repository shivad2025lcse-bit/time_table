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
        <input id="rsCourse" value="BE-CSE" />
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

  it('uses actual enrolled student count for Class Strength, majority venue for Classroom, and identical AY for Sem pairs (1-2, 3-4, 5-6, 7-8)', () => {
    document.body.innerHTML = `<div id="ttTitleHeader">II CSE B</div>`;
    loadFrontendWithMocks();

    window.currentUserRole = 'ADMIN';
    window.currentSection = 'II CSE B';
    window.currentTimetableSection = 'II CSE B';
    window.currentTimetableEntriesLoaded = true;
    window.dbSectionsCache = [
      { id: 10, sectionName: 'II CSE B', semester: 3, studentCount: 40, batchStartYear: 2026, activeAcademicYear: '2027-2028' },
    ];
    window.sectionSemesterLayoutsCache = [
      { sectionName: 'II CSE B', semester: 3, academicYear: '2027-2028', batchStartYear: 2026 },
    ];

    // 20 enrolled students in II CSE B + 5 in another class
    window.studentsRoster = [
      ...Array.from({ length: 20 }, (_, i) => ({
        id: i + 1,
        section: { sectionName: 'II CSE B' },
        sec: 'II CSE B',
        semester: 3,
        batchStartYear: 2026,
      })),
      ...Array.from({ length: 5 }, (_, i) => ({
        id: 100 + i,
        section: { sectionName: 'II CSE A' },
        sec: 'II CSE A',
        semester: 3,
        batchStartYear: 2026,
      })),
    ];
    window._studentsRosterLoadedFromApi = true;

    // 6 periods in FF05, 3 periods in Cloud Lab, 1 in Library -> Classroom:[FF05]
    window.currentTimetableEntries = [
      { sectionName: 'II CSE B', semester: 3, academicYear: '2027-2028', day: 'Monday', slotNumber: 1, subjectName: 'OS', roomNumber: 'FF05' },
      { sectionName: 'II CSE B', semester: 3, academicYear: '2027-2028', day: 'Monday', slotNumber: 2, subjectName: 'CC', roomNumber: 'FF05' },
      { sectionName: 'II CSE B', semester: 3, academicYear: '2027-2028', day: 'Monday', slotNumber: 3, subjectName: 'CC LAB', labName: 'Cloud Lab' },
      { sectionName: 'II CSE B', semester: 3, academicYear: '2027-2028', day: 'Monday', slotNumber: 4, subjectName: 'CC LAB', labName: 'Cloud Lab' },
      { sectionName: 'II CSE B', semester: 3, academicYear: '2027-2028', day: 'Tuesday', slotNumber: 1, subjectName: 'DM', roomNumber: 'FF05' },
      { sectionName: 'II CSE B', semester: 3, academicYear: '2027-2028', day: 'Tuesday', slotNumber: 2, subjectName: 'JAVA', roomNumber: 'FF05' },
      { sectionName: 'II CSE B', semester: 3, academicYear: '2027-2028', day: 'Wednesday', slotNumber: 1, subjectName: 'PS', roomNumber: 'FF 05' },
      { sectionName: 'II CSE B', semester: 3, academicYear: '2027-2028', day: 'Thursday', slotNumber: 1, subjectName: 'EVS', roomNumber: 'FF05' },
      { sectionName: 'II CSE B', semester: 3, academicYear: '2027-2028', day: 'Friday', slotNumber: 5, subjectName: 'LIB', roomNumber: 'Library' },
    ];

    const model = window._buildLiveClassTimetableExportData('II CSE B');
    expect(model.rightTop).toBe('Class Strength: 20');
    expect(model.leftBottom).toBe('Classroom:[FF05]');

    // When 0 enrolled students exist in roster (and legacy studentCount=40), strengthCount is 0 (never 40 or 70)
    window.studentsRoster = [];
    const zeroModel = window._buildLiveClassTimetableExportData('II CSE B');
    expect(zeroModel.rightTop).toBe('Class Strength: 0');

    // Student View uses backend-supplied classStrength
    window.currentUserRole = 'STUDENT';
    window.currentStudentClassStrength = 20;
    window.currentStudentBatchStartYear = 2026;
    const yearPairs = [
      [1, 2, '2026-2027', '2026 - 2027'],
      [3, 4, '2027-2028', '2027 - 2028'],
      [5, 6, '2028-2029', '2028 - 2029'],
      [7, 8, '2029-2030', '2029 - 2030'],
    ];
    for (const [oddSem, evenSem, ayNorm, ayDisp] of yearPairs) {
      window.currentStudentSemester = oddSem;
      window.currentStudentAcademicYear = ayNorm;
      const mOdd = window._buildLiveClassTimetableExportData('II CSE B');
      window.currentStudentSemester = evenSem;
      const mEven = window._buildLiveClassTimetableExportData('II CSE B');
      expect(mOdd.rightTop).toBe('Class Strength: 20');
      expect(mOdd.batchLine).toContain(`[Academic Year: ${ayDisp}]`);
      expect(mEven.batchLine).toContain(`[Academic Year: ${ayDisp}]`);
    }

    // Sem 4 inherits partner Sem 3's AY (2027-2028) and Sem 1/2, 5/6, 7/8 compute matching AYs from cohort batch
    expect(window._resolveAvtSectionMetadata('II CSE B', 1).academicYear).toBe('2026-2027');
    expect(window._resolveAvtSectionMetadata('II CSE B', 2).academicYear).toBe('2026-2027');
    expect(window._resolveAvtSectionMetadata('II CSE B', 3).academicYear).toBe('2027-2028');
    expect(window._resolveAvtSectionMetadata('II CSE B', 4).academicYear).toBe('2027-2028');
    expect(window._resolveAvtSectionMetadata('II CSE B', 5).academicYear).toBe('2028-2029');
    expect(window._resolveAvtSectionMetadata('II CSE B', 6).academicYear).toBe('2028-2029');
    expect(window._resolveAvtSectionMetadata('II CSE B', 7).academicYear).toBe('2029-2030');
    expect(window._resolveAvtSectionMetadata('II CSE B', 8).academicYear).toBe('2029-2030');
  });

  it('sanitizes duplicate subject codes, OCR border pipes, V2aTes2/wr/Borer gibberish, and stacked lab repeats in Course Title exports', () => {
    document.body.innerHTML = `<div id="ttTitleHeader">II CSE C</div>`;
    loadFrontendWithMocks();

    expect(window._sanitizeExtractedCourseMeta('CC', 'U23IT402', 'U23IT402 N So U23IT402 Cloud Computing').fullTitle)
      .toBe('U23IT402 Cloud Computing');
    expect(window._sanitizeExtractedCourseMeta('CC LAB', 'V2aTes2', 'V2aTes2 Cloud Computing Laboratory').fullTitle)
      .toBe('Cloud Computing Laboratory');
    expect(window._sanitizeExtractedCourseMeta('PS', 'U23MA209', 'U23MA209 1U23MA209 Probability and Statistics').fullTitle)
      .toBe('U23MA209 Probability and Statistics');
    expect(window._sanitizeExtractedCourseMeta('EVS', 'U23MCS03', 'U23MCS03 U2IMCS03 Environmental Science |').fullTitle)
      .toBe('U23MCS03 Environmental Science');
    expect(window._sanitizeExtractedCourseMeta('OE', 'U23ME06', 'U23ME06 U23MED6 Business Ethics, Corporate Social Responsibilities and Governance').fullTitle)
      .toBe('U23ME06 Business Ethics, Corporate Social Responsibilities and Governance');
    expect(window._sanitizeExtractedCourseMeta('OS LAB', 'OS LAB', 'wr ------').fullTitle)
      .toBe('');
    expect(window._sanitizeExtractedCourseMeta('LIB', 'LIB', 'Borer |').fullTitle)
      .toBe('Library Hour');
    expect(window._sanitizeExtractedCourseMeta('FSD', 'U23CS494', 'U23CS494 Full Stack Development 235494 Full Stack Development (Project) # U23CS494 Full Stack Development (Laboratory)').fullTitle)
      .toBe('U23CS494 Full Stack Development');
    expect(window._sanitizeExtractedCourseMeta('CN', 'U23EC384', 'U23EC384 Computer Networks U23EC384 Computer Networks (Laboratory)').fullTitle)
      .toBe('U23EC384 Computer Networks');

    window.currentUserRole = 'ADMIN';
    window.currentSection = 'II CSE C';
    window.currentTimetableSection = 'II CSE C';
    window.currentTimetableEntriesLoaded = true;
    window.dbSectionsCache = [
      { id: 12, sectionName: 'II CSE C', semester: 4, studentCount: 40, batchStartYear: 2025, activeAcademicYear: '2026-2027', enrolledStudentCount: 6 },
    ];
    window.studentsRoster = Array.from({ length: 6 }, (_, i) => ({
      id: i + 1,
      section: { sectionName: 'II CSE C' },
      sec: 'II CSE C',
      semester: 4,
      batchStartYear: 2025,
    }));
    window._studentsRosterLoadedFromApi = true;

    window.adminResources.subjects = [
      { short: 'OS', code: 'U23CB401', title: 'Operating Systems', dept: 'CSE', semester: 4 },
      { short: 'OS LAB', code: 'OS LAB', title: 'wr ------', dept: 'CSE', semester: 4 },
      { short: 'CC', code: 'U23IT402', title: 'U23IT402 N So U23IT402 Cloud Computing', dept: 'CSE', semester: 4 },
      { short: 'CC LAB', code: 'V2aTes2', title: 'V2aTes2 Cloud Computing Laboratory', dept: 'CSE', semester: 4 },
      { short: 'LIB', code: 'LIB', title: 'Borer |', dept: 'CSE', semester: 4 },
      { short: 'SS', code: 'SS', title: 'Soft Skills |', dept: 'CSE', semester: 4 },
      { short: 'TWM', code: 'TWM', title: 'Tutor Ward Meet |', dept: 'CSE', semester: 4 },
    ];

    window.currentTimetableEntries = [
      { sectionName: 'II CSE C', semester: 4, academicYear: '2026-2027', day: 'Monday', slotNumber: 1, subjectName: 'OS', roomNumber: 'SF 05' },
      { sectionName: 'II CSE C', semester: 4, academicYear: '2026-2027', day: 'Monday', slotNumber: 2, subjectName: 'CC', roomNumber: 'SF 05' },
      { sectionName: 'II CSE C', semester: 4, academicYear: '2026-2027', day: 'Tuesday', slotNumber: 5, subjectName: 'CC LAB', labName: 'Cloud Lab' },
      { sectionName: 'II CSE C', semester: 4, academicYear: '2026-2027', day: 'Wednesday', slotNumber: 3, subjectName: 'SS', roomNumber: 'SF 05' },
      { sectionName: 'II CSE C', semester: 4, academicYear: '2026-2027', day: 'Thursday', slotNumber: 5, subjectName: 'OS LAB', labName: 'Full Stack Lab' },
      { sectionName: 'II CSE C', semester: 4, academicYear: '2026-2027', day: 'Friday', slotNumber: 7, subjectName: 'LIB', roomNumber: 'Library' },
      { sectionName: 'II CSE C', semester: 4, academicYear: '2026-2027', day: 'Saturday', slotNumber: 7, subjectName: 'TWM', roomNumber: 'SF 05' },
    ];

    const model = window._buildLiveClassTimetableExportData('II CSE C');
    const byShort = Object.fromEntries(model.courseRows.map((r) => [r.short, r.title]));
    expect(byShort['CC']).toBe('U23IT402 Cloud Computing');
    expect(byShort['CC LAB']).toBe('Cloud Computing Laboratory');
    expect(byShort['OS LAB']).toBe('Operating Systems (Laboratory)');
    expect(byShort['LIB']).toBe('Library Hour');
    expect(byShort['SS']).toBe('Soft Skills');
    expect(byShort['TWM']).toBe('Tutor Ward Meet');
  });

  it('separates faculty covered periods into Normal Class, Lab, and Project per faculty and per assigned class', () => {
    loadFrontendWithMocks();
    const teacher = { id: 10, employeeId: 'FAC_DANU', firstName: 'R.M.', lastName: 'Danushree', displayName: 'R.M.Danushree', department: { code: 'CSE', name: 'CSE' } };
    const sections = [
      { id: 1, sectionName: 'II CSE C', semester: 4, year: 'II', department: { code: 'CSE', name: 'CSE' }, course: { code: 'BTECH-CSE' } },
      { id: 2, sectionName: 'II CSE B', semester: 4, year: 'II', department: { code: 'CSE', name: 'CSE' }, course: { code: 'BTECH-CSE' } },
    ];
    // Synthetic weekday: Monday 2026-12-07 & Tuesday 2026-12-08
    const cal = { title: 'Even Sem', startDate: '2026-12-07', endDate: '2026-12-08', holidays: [] };
    const allEntries = [
      { id: 1, sectionName: 'II CSE C', day: 'Monday', slotNumber: 1, subjectName: 'FSD (U23CS404)', roomNumber: 'SF 05', teacher },
      { id: 2, sectionName: 'II CSE C', day: 'Monday', slotNumber: 3, subjectName: 'FSD LAB (FSDLAB)', roomNumber: 'SF 05', teacher },
      { id: 3, sectionName: 'II CSE C', day: 'Monday', slotNumber: 4, subjectName: 'FSD LAB (FSDLAB)', roomNumber: 'SF 05', teacher },
      { id: 4, sectionName: 'II CSE B', day: 'Tuesday', slotNumber: 5, subjectName: 'FSD PROJECT', roomNumber: 'SF 05', teacher },
    ];

    const allModel = window._computeFacultyCoverageHistoryModel({
      role: 'ADMIN',
      myTeacher: teacher,
      teachers: [teacher],
      substitutionsList: [],
      coverageList: [],
      sections,
      teacherEntries: allEntries,
      allEntries,
      activeAcademicCalendar: cal,
      selectedFacultyKey: 'ALL',
      selectedSectionName: 'ALL',
      roleFilter: 'ALL',
      categoryFilter: 'ALL',
      asOfDate: '2026-12-08',
    });

    expect(allModel.summaryRows).toHaveLength(1);
    expect(allModel.summaryRows[0].totalCoveredCount).toBe(4);
    expect(allModel.summaryRows[0].normalCount).toBe(1);
    expect(allModel.summaryRows[0].labCount).toBe(2);
    expect(allModel.summaryRows[0].projectCount).toBe(1);
    expect(allModel.categorySummaryCounts).toEqual({ ALL: 4, NORMAL: 1, LAB: 2, PROJECT: 1 });
    expect(allModel.classSummaryRows).toHaveLength(2);
    const secC = allModel.classSummaryRows.find((r) => r.section === 'II CSE C');
    const secB = allModel.classSummaryRows.find((r) => r.section === 'II CSE B');
    expect(secC.normalCount).toBe(1);
    expect(secC.labCount).toBe(2);
    expect(secC.projectCount).toBe(0);
    expect(secB.projectCount).toBe(1);

    const labOnly = window._computeFacultyCoverageHistoryModel({
      role: 'FACULTY',
      myTeacher: teacher,
      teachers: [teacher],
      substitutionsList: [],
      coverageList: [],
      sections,
      teacherEntries: allEntries,
      allEntries,
      activeAcademicCalendar: cal,
      categoryFilter: 'LAB',
      asOfDate: '2026-12-08',
    });
    expect(labOnly.detailRows).toHaveLength(2);
    expect(labOnly.detailRows.every((r) => r.periodCategory === 'LAB')).toBe(true);

    const projectOnly = window._computeFacultyCoverageHistoryModel({
      role: 'FACULTY',
      myTeacher: teacher,
      teachers: [teacher],
      substitutionsList: [],
      coverageList: [],
      sections,
      teacherEntries: allEntries,
      allEntries,
      activeAcademicCalendar: cal,
      categoryFilter: 'PROJECT',
      asOfDate: '2026-12-08',
    });
    expect(projectOnly.detailRows).toHaveLength(1);
    expect(projectOnly.detailRows[0].periodCategory).toBe('PROJECT');
  });

  it('credits mutually interchanged periods accurately to swapped faculty with zero absent leave count', () => {
    loadFrontendWithMocks();
    const facA = { id: 21, employeeId: 'FAC_A', firstName: 'Kumar', lastName: 'R', displayName: 'Mr. Kumar', department: { code: 'CSE', name: 'CSE' } };
    const facB = { id: 22, employeeId: 'FAC_B', firstName: 'Priya', lastName: 'S', displayName: 'Ms. Priya', department: { code: 'CSE', name: 'CSE' } };
    const sections = [{ id: 1, sectionName: 'II CSE C', semester: 4, year: 'II', department: { code: 'CSE', name: 'CSE' }, course: { code: 'BTECH-CSE' } }];
    const cal = { title: 'Even Sem', startDate: '2026-12-07', endDate: '2026-12-07', holidays: [] };
    const allEntries = [
      { id: 1, sectionName: 'II CSE C', day: 'Monday', slotNumber: 2, subjectName: 'JAVA', roomNumber: 'FF 05', teacher: facA },
      { id: 2, sectionName: 'II CSE C', day: 'Monday', slotNumber: 5, subjectName: 'DBMS LAB', roomNumber: 'FS LAB', teacher: facB },
    ];
    const substitutionsList = [
      { id: 101, date: '2026-12-07', day: 'Monday', sectionName: 'II CSE C', periodIndex: 1, subjectName: 'DBMS LAB', venueName: 'FS LAB', originalFaculty: 'Mr. Kumar', substituteFaculty: 'Ms. Priya', reason: 'Period Interchange Accepted (P2 <-> P5)', approvalStatus: 'APPROVED' },
      { id: 102, date: '2026-12-07', day: 'Monday', sectionName: 'II CSE C', periodIndex: 4, subjectName: 'JAVA', venueName: 'FF 05', originalFaculty: 'Ms. Priya', substituteFaculty: 'Mr. Kumar', reason: 'Period Interchange Accepted (P5 <-> P2)', approvalStatus: 'APPROVED' },
    ];

    const model = window._computeFacultyCoverageHistoryModel({
      role: 'ADMIN',
      teachers: [facA, facB],
      substitutionsList,
      coverageList: [],
      sections,
      teacherEntries: allEntries,
      allEntries,
      activeAcademicCalendar: cal,
      asOfDate: '2026-12-07',
    });

    const rowA = model.summaryRows.find((r) => r.employeeId === 'FAC_A');
    const rowB = model.summaryRows.find((r) => r.employeeId === 'FAC_B');
    expect(rowA).toBeDefined();
    expect(rowB).toBeDefined();
    expect(rowA.coveredByCount).toBe(1);
    expect(rowA.normalCount).toBe(1);
    expect(rowA.labCount).toBe(0);
    expect(rowA.absentLeaveCount).toBe(0);
    expect(rowB.coveredByCount).toBe(1);
    expect(rowB.labCount).toBe(1);
    expect(rowB.normalCount).toBe(0);
    expect(rowB.absentLeaveCount).toBe(0);
    expect(model.detailRows.every((r) => r.isInterchange === true)).toBe(true);
  });

  it('maps Indian engineering departments to accurate B.E. vs B.Tech. course codes', () => {
    loadFrontendWithMocks();
    expect(window.resolveIndianDegreeCourse('CSE')).toBe('BE-CSE');
    expect(window.resolveIndianDegreeCourse('IT')).toBe('BTECH-IT');
    expect(window.resolveIndianDegreeCourse('AI&DS')).toBe('BTECH-AIDS');
    expect(window.resolveIndianDegreeCourse('AI&ML')).toBe('BE-AIML');
    expect(window.resolveIndianDegreeCourse('ECE')).toBe('BE-ECE');
    expect(window.resolveIndianDegreeCourse('EEE')).toBe('BE-EEE');
    expect(window.resolveIndianDegreeCourse('MECH')).toBe('BE-MECH');
    expect(window.resolveIndianDegreeCourse('Mechanical Engineering')).toBe('BE-MECH');
    expect(window.resolveIndianDegreeCourse('CIVIL')).toBe('BE-CIVIL');
    expect(window.resolveIndianDegreeCourse('CSBS')).toBe('BTECH-CSBS');
    expect(window.resolveIndianDegreeCourse('CCE')).toBe('BE-CCE');
    expect(window.normalizeIndianCourseCode('BTECH-CSE', 'CSE')).toBe('BE-CSE');
    expect(window.normalizeIndianCourseCode('BE-IT', 'IT')).toBe('BTECH-IT');
    expect(window.normalizeIndianCourseCode('ME-CSE', 'CSE')).toBe('ME-CSE');
  });

  it('preserves multi-digit keyboard future dates while rejecting past dates on blur/idle', () => {
    document.body.innerHTML = `
      <input type="date" id="interchangeDateInput" min="2026-12-18" value="2026-12-18" />
      <select id="interchangeMyPeriodSelect"></select>
      <select id="interchangeTargetSlotSelect"></select>
      <button type="submit" id="submitPeriodInterchangeBtn"></button>
      <div id="interchangeFormStatusNote" class="d-none"></div>
    `;
    loadFrontendWithMocks();

    const today = window.todayDateStr();
    const input = document.getElementById('interchangeDateInput');
    const submitBtn = document.getElementById('submitPeriodInterchangeBtn');
    input.setAttribute('min', today);

    // Simulate typing first digit '2' on the way to '25' -> browser transiently sets day 02
    input.focus();
    input.value = '2026-12-02';
    window.onInterchangeDateKeyDown();
    window.onInterchangeDateInput();
    expect(input.value).toBe('2026-12-02');
    expect(submitBtn.disabled).toBe(true);

    // Completing second digit '5' (future date 2099-12-25) keeps typed value & re-enables submit
    input.value = '2099-12-25';
    window.onInterchangeDateKeyDown();
    window.onInterchangeDateChange();
    expect(input.value).toBe('2099-12-25');
    expect(submitBtn.disabled).toBe(false);

    // Leaving a typed past date resets to today on blur
    input.value = '2020-01-01';
    input.blur();
    window.onInterchangeDateBlur();
    expect(input.value).toBe(today);
    expect(input.getAttribute('min')).toBe(today);
  });

  it('disables Period Interchange on Academic Calendar holidays just like Leave and Substitution', async () => {
    document.body.innerHTML = `
      <input type="date" id="interchangeDateInput" min="2026-12-18" value="2026-12-19" />
      <select id="interchangeMyPeriodSelect"></select>
      <select id="interchangeTargetSlotSelect"></select>
      <input type="text" id="interchangeReasonInput" />
      <button type="submit" id="submitPeriodInterchangeBtn"></button>
      <div id="interchangeFormStatusNote" class="d-none"></div>
    `;
    loadFrontendWithMocks();

    window.currentUserRole = 'FACULTY';
    window._activeAcademicCalendar = {
      id: 1,
      title: 'ODD Semester 2026-2027',
      sundayHoliday: true,
      firstThirdSatHoliday: true,
      allSaturdaysHoliday: false,
      holidays: [{ date: '2099-12-25', label: 'Christmas Holiday', type: 'HOLIDAY' }]
    };

    const dateInput = document.getElementById('interchangeDateInput');
    const mySel = document.getElementById('interchangeMyPeriodSelect');
    const tgtSel = document.getElementById('interchangeTargetSlotSelect');
    const reasonInput = document.getElementById('interchangeReasonInput');
    const submitBtn = document.getElementById('submitPeriodInterchangeBtn');
    const noteEl = document.getElementById('interchangeFormStatusNote');

    // 2099-12-25 is a declared holiday -> disables selects, reason, submit, and shows calendar holiday alert
    dateInput.value = '2099-12-25';
    await window.refreshPeriodInterchangeTab('2099-12-25');
    expect(mySel.disabled).toBe(true);
    expect(tgtSel.disabled).toBe(true);
    expect(reasonInput.disabled).toBe(true);
    expect(submitBtn.disabled).toBe(true);
    expect(noteEl.textContent).toContain('Christmas Holiday');

    // Year-specific holiday (II Year only) blocks II CSE C but keeps III CSE A working;
    // Admin cancelling leave re-enables both Interchange & Coverage counting
    const yearScopedCal = {
      id: 2,
      title: 'Year Scoped Calendar',
      sundayHoliday: true,
      firstThirdSatHoliday: true,
      allSaturdaysHoliday: false,
      holidays: [
        { date: '2026-12-25', endDate: '2027-01-03', label: 'Winter Holidays', type: 'HOLIDAY', years: [2] }
      ]
    };
    expect(window._evaluateDateAgainstAcademicCalendar('2026-12-25', yearScopedCal, 'II CSE C').workingDay).toBe(false);
    expect(window._evaluateDateAgainstAcademicCalendar('2026-12-25', yearScopedCal, 'III CSE A').workingDay).toBe(true);

    // Admin cancels leave for 2026-12-25..2026-12-26 -> becomes Working Day for II CSE C too
    const updatedCal = {
      ...yearScopedCal,
      holidays: [
        ...yearScopedCal.holidays,
        { date: '2026-12-25', endDate: '2026-12-26', label: 'Leave Cancelled — Working Day', type: 'WORKING', years: [2] }
      ]
    };
    expect(window._evaluateDateAgainstAcademicCalendar('2026-12-25', updatedCal, 'II CSE C').workingDay).toBe(true);
    expect(window._evaluateDateAgainstAcademicCalendar('2026-12-26', updatedCal, 'II CSE C').workingDay).toBe(true);
    expect(window._evaluateDateAgainstAcademicCalendar('2026-12-28', updatedCal, 'II CSE C').workingDay).toBe(false);
  });

  it('shows exact notification count on the header bell badge per role (Faculty, Student, Admin)', () => {
    document.body.innerHTML = `<span id="headerNotifBadge" style="display:none">0</span>`;
    loadFrontendWithMocks();

    const today = window.todayDateStr();
    const badge = document.getElementById('headerNotifBadge');

    // 1. Faculty sees incoming/decision interchange notifications & leaves targeted to them
    window.currentUserRole = 'FACULTY';
    localStorage.setItem('sece_effective_role', 'FACULTY');
    localStorage.setItem('user_info', JSON.stringify({ role: 'ROLE_FACULTY', username: 'fkeerj012345' }));
    window.currentFacultyProfile = { id: 5, userUsername: 'fkeerj012345', name: 'Keerthika J', displayName: 'Keerthika J' };

    window.updateWebsiteNotificationBadge([
      { _id: 1, date: today, day: 'Friday', period: 6, section: 'II CSE C', originalFaculty: 'Keerthika J', staff: 'Mr.R.Karthick', reason: 'Period Interchange Declined', source: 'interchange_declined' },
      { _id: 2, date: today, day: 'Friday', period: 3, section: 'II CSE A', originalFaculty: 'Someone Else', staff: 'Another Peer', reason: 'Unrelated swap', source: 'interchange_request' },
    ]);
    expect(badge.textContent).toBe('1');
    expect(badge.style.display).toBe('inline-flex');

    // Two notifications for Faculty -> badge becomes '2'
    window.updateWebsiteNotificationBadge([
      { _id: 1, date: today, day: 'Friday', period: 6, section: 'II CSE C', originalFaculty: 'Keerthika J', staff: 'Mr.R.Karthick', reason: 'Period Interchange Declined', source: 'interchange_declined' },
      { _id: 3, date: today, day: 'Friday', period: 4, section: 'II CSE C', originalFaculty: 'Ms.Priya', staff: 'Keerthika J', reason: 'Incoming Swap Request', source: 'interchange_request' },
    ]);
    expect(badge.textContent).toBe('2');
    expect(badge.style.display).toBe('inline-flex');

    // Past-dated notifications vanish (count 0 -> hidden)
    window.updateWebsiteNotificationBadge([
      { _id: 4, date: '2020-01-01', day: 'Wednesday', period: 6, section: 'II CSE C', originalFaculty: 'Keerthika J', staff: 'Mr.R.Karthick', reason: 'Old expired', source: 'interchange_declined' },
    ]);
    expect(badge.textContent).toBe('0');
    expect(badge.style.display).toBe('none');

    // 2. Student only counts accepted interchange / period notifications for their own class
    window.currentUserRole = 'STUDENT';
    localStorage.setItem('sece_effective_role', 'STUDENT');
    localStorage.setItem('user_info', JSON.stringify({ role: 'ROLE_STUDENT', username: '71812401001' }));
    window.currentStudentSection = 'II CSE C';
    window.updateWebsiteNotificationBadge([
      { _id: 10, date: today, day: 'Friday', period: 6, section: 'II CSE C', originalFaculty: 'Keerthika J', staff: 'Mr.R.Karthick', reason: 'Pending swap', source: 'interchange_request' },
      { _id: 11, date: today, day: 'Friday', period: 6, section: 'II CSE C', originalFaculty: 'Keerthika J', staff: 'Mr.R.Karthick', reason: 'Confirmed swap', source: 'interchange_accepted' },
      { _id: 12, date: today, day: 'Friday', period: 2, section: 'II CSE A', originalFaculty: 'Dr.A', staff: 'Dr.B', reason: 'Other class swap', source: 'interchange_accepted' },
    ]);
    expect(badge.textContent).toBe('1');
    expect(badge.style.display).toBe('inline-flex');

    // 3. Admin counts all active notifications across classes
    window.currentUserRole = 'ADMIN';
    localStorage.setItem('sece_effective_role', 'ADMIN');
    localStorage.setItem('user_info', JSON.stringify({ role: 'ROLE_ADMIN', username: 'shiva25012007' }));
    window.updateWebsiteNotificationBadge([
      { _id: 20, date: today, day: 'Friday', period: 6, section: 'II CSE C', originalFaculty: 'Keerthika J', staff: 'Mr.R.Karthick', reason: 'Swap request', source: 'interchange_request' },
      { _id: 21, date: today, day: 'Friday', period: 1, section: 'II CSE A', originalFaculty: 'Admin', staff: 'Admin', reason: 'Class TT Updated Today', source: 'class_tt_update' },
    ]);
    expect(badge.textContent).toBe('2');
    expect(badge.style.display).toBe('inline-flex');
  });
});
