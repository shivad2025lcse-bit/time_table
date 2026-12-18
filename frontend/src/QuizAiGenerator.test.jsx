// @vitest-environment jsdom
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { afterEach, describe, expect, it } from 'vitest';

afterEach(() => {
  document.body.innerHTML = '';
  sessionStorage.clear();
});

function loadQuizModule(fetchImpl) {
  const memSession = new Map();
  const sessShim = {
    getItem: (k) => (memSession.has(String(k)) ? memSession.get(String(k)) : null),
    setItem: (k, v) => { memSession.set(String(k), String(v)); },
    removeItem: (k) => { memSession.delete(String(k)); },
    clear: () => { memSession.clear(); },
  };
  Object.defineProperty(globalThis, 'sessionStorage', { value: sessShim, configurable: true, writable: true });
  Object.defineProperty(window, 'sessionStorage', { value: sessShim, configurable: true, writable: true });

  const memLocal = new Map([['jwt_token', 'test-jwt']]);
  const localShim = {
    getItem: (k) => (memLocal.has(String(k)) ? memLocal.get(String(k)) : null),
    setItem: (k, v) => { memLocal.set(String(k), String(v)); },
    removeItem: (k) => { memLocal.delete(String(k)); },
    clear: () => { memLocal.clear(); },
  };
  Object.defineProperty(globalThis, 'localStorage', { value: localShim, configurable: true, writable: true });
  Object.defineProperty(window, 'localStorage', { value: localShim, configurable: true, writable: true });

  globalThis.fetch = fetchImpl || (async () => ({ ok: true, json: async () => ({ questions: [] }) }));
  class MockModal {
    show() {}
    hide() {}
    static getOrCreateInstance() {
      return new MockModal();
    }
  }
  window.bootstrap = {
    Tab: class { show() {} },
    Modal: MockModal,
  };
  globalThis.bootstrap = window.bootstrap;

  if (!globalThis.__quizJsEvaluated) {
    const quizJs = fs.readFileSync(path.resolve(__dirname, '../public/js/quiz.js'), 'utf8');
    vm.runInThisContext(quizJs, { filename: 'quiz.js' });
    globalThis.__quizJsEvaluated = true;
  }
  window.initQuizSystem?.();
}

describe('AI Quiz Generator frontend deduplication and selection', () => {
  it('renders Balanced Mix difficulty, Reset History button, and passes prior stems across regenerations', async () => {
    const sentPayloads = [];
    let callIdx = 0;
    const batches = [
      {
        providerUsed: 'Academic Smart Agent',
        modelUsed: 'Zero-Repeat Stratifier v3 (Mixed)',
        uniqueCount: 2,
        duplicatesFiltered: 1,
        questions: [
          {
            questionText: 'What is a Semaphore in OS?',
            type: 'MCQ',
            options: 'Sync tool,Disk driver,Compiler,Socket',
            correctAnswer: 'Sync tool',
            marks: 5,
            topicConcept: 'Synchronization',
            difficulty: 'Easy',
          },
          {
            questionText: 'Why does Priority Inheritance mitigate Priority Inversion?',
            type: 'MCQ',
            options: 'Boosts lock owner,Kills thread,Drops queue,Halts CPU',
            correctAnswer: 'Boosts lock owner',
            marks: 15,
            topicConcept: 'Real-Time Scheduling',
            difficulty: 'Hard',
          },
        ],
      },
      {
        providerUsed: 'Academic Smart Agent',
        modelUsed: 'Zero-Repeat Stratifier v3 (Mixed)',
        uniqueCount: 1,
        duplicatesFiltered: 1,
        questions: [
          {
            questionText: 'What is a Semaphore in OS?',
            type: 'MCQ',
            options: 'Sync tool,Disk driver,Compiler,Socket',
            correctAnswer: 'Sync tool',
            marks: 5,
            topicConcept: 'Synchronization',
            difficulty: 'Easy',
          },
          {
            questionText: 'How does Copy-on-Write speed up POSIX fork()?',
            type: 'MCQ',
            options: 'Shares pages until write,Formats RAM,Skips PCB,Uses swap only',
            correctAnswer: 'Shares pages until write',
            marks: 15,
            topicConcept: 'Copy-on-Write',
            difficulty: 'Hard',
          },
        ],
      },
    ];

    loadQuizModule(async (_url, opts) => {
      sentPayloads.push(JSON.parse(opts.body));
      const payload = batches[Math.min(callIdx++, batches.length - 1)];
      return { ok: true, json: async () => payload };
    });

    const diffOpts = [...document.querySelectorAll('#aiDifficulty option')].map((o) => o.value);
    expect(diffOpts).toEqual(['Easy', 'Medium', 'Hard', 'Mixed']);
    expect(document.getElementById('aiResetHistoryBtn')).not.toBeNull();
    expect(document.getElementById('aiTopicSuggestions')).not.toBeNull();

    document.getElementById('aiTopic').value = 'Operating Systems';
    document.getElementById('aiDifficulty').value = 'Mixed';
    document.getElementById('aiNumQ').value = '2';

    await window.quizGenerateAI({ preventDefault: () => {} });
    expect(document.querySelectorAll('#fqQuestionsWrap .cc-q-card')).toHaveLength(2);
    expect(document.querySelector('#fqQuestionsWrap .q-concept-badge').textContent).toContain('Synchronization');

    // Second generation in APPEND mode excludes both previous stems AND drops any accidental duplicate returned
    document.getElementById('aiInsertMode').value = 'APPEND';
    await window.quizGenerateAI({ preventDefault: () => {} });
    expect(sentPayloads[1].excludeQuestions).toContain('What is a Semaphore in OS?');
    expect(sentPayloads[1].excludeQuestions).toContain('Why does Priority Inheritance mitigate Priority Inversion?');
    // Still 3 unique cards (duplicate "What is a Semaphore in OS?" dropped client-side)
    expect(document.querySelectorAll('#fqQuestionsWrap .cc-q-card')).toHaveLength(3);
  });

  it('allows up to 200 unique questions in #aiNumQ and renders 100-question batch with accurate totals', async () => {
    const sentPayloads = [];
    const generatedBatch = Array.from({ length: 100 }, (_, idx) => ({
      questionText: `In Cloud Computing, which mechanism uniquely solves Distributed Challenge #${idx + 1}?`,
      type: 'MCQ',
      options: `Mechanism-${idx + 1},Distractor-A-${idx + 1},Distractor-B-${idx + 1},Distractor-C-${idx + 1}`,
      correctAnswer: `Mechanism-${idx + 1}`,
      marks: 10,
      topicConcept: `Cloud Concept ${idx + 1}`,
      difficulty: 'Medium',
    }));

    loadQuizModule(async (_url, opts) => {
      sentPayloads.push(JSON.parse(opts.body));
      return {
        ok: true,
        json: async () => ({
          providerUsed: 'Academic Smart Agent',
          modelUsed: 'Zero-Repeat Stratifier v4 (Medium)',
          uniqueCount: 100,
          duplicatesFiltered: 0,
          questions: generatedBatch,
        }),
      };
    });

    const numInput = document.getElementById('aiNumQ');
    expect(numInput.getAttribute('min')).toBe('1');
    expect(numInput.getAttribute('max')).toBe('200');
    expect(numInput.checkValidity()).toBe(true);
    expect(document.querySelector('#fqAiTab .cc-ai-studio .cc-ai-top-grid')).not.toBeNull();
    expect(document.querySelectorAll('#fqAiTab .cc-ai-split-grid .cc-ai-subcard')).toHaveLength(2);
    expect(document.querySelector('#fqAiTab .cc-ai-footer')).not.toBeNull();

    numInput.value = '100';
    expect(numInput.checkValidity()).toBe(true);

    document.getElementById('aiTopic').value = 'Cloud Computing';
    document.getElementById('aiNotes').value = 'INTRO';
    document.getElementById('aiDifficulty').value = 'Medium';

    await window.quizGenerateAI({ preventDefault: () => {} });

    expect(sentPayloads).toHaveLength(1);
    expect(sentPayloads[0].count).toBe(100);
    expect(sentPayloads[0].topic).toBe('Cloud Computing');
    expect(document.querySelectorAll('#fqQuestionsWrap .cc-q-card')).toHaveLength(100);
    const qSummaryEl = document.getElementById('fqSummaryQCount');
    const mSummaryEl = document.getElementById('fqSummaryMarks');
    expect(qSummaryEl.innerText || qSummaryEl.textContent).toBe('100 Questions');
    expect(mSummaryEl.innerText || mSummaryEl.textContent).toBe('1000 Marks');
  }, 15000);

  it('renders concise weak-topic pills and teaching improvement box instead of giant paragraph for failed students', async () => {
    const failedSubmissions = [
      {
        id: 77,
        percentage: 0.0,
        totalScore: 0,
        submittedAt: '2026-12-17T10:25:00Z',
        startedAt: '2026-12-17T10:20:00Z',
        student: { registerNumber: '25cs303', name: 'dwarakeshhh G' },
        answers: [
          { isCorrect: false, question: { topicConcept: 'Core Fundamentals', questionText: 'Which data structure follows LIFO order?' } },
          { isCorrect: false, question: { topicConcept: 'Core Fundamentals', questionText: 'What is worst-case complexity of Binary Search? [Add gemini.api.key in application.properties for real AI questions]' } },
          { isCorrect: false, question: { topicConcept: 'Core Fundamentals', questionText: 'Why does Binary Search fail on unsorted arrays?' } },
          { isCorrect: false, question: { topicConcept: 'Core Fundamentals', questionText: 'What is the midpoint overflow fix in Binary Search?' } },
        ],
        aiWeaknessAnalysis: 'AI Analysis: The student seems to struggle with the following concepts based on incorrect answers: [What is the primary purpose of BINARY SEARCH? [Add gemini.api.key in application.properties for real AI questions] (Topic: Core Fundamentals)]. Recommend reviewing these topics.',
      },
    ];

    loadQuizModule(async (url) => {
      if (String(url).endsWith('/results/weak')) {
        return { ok: true, json: async () => failedSubmissions };
      }
      if (String(url).endsWith('/results')) {
        return { ok: true, json: async () => failedSubmissions };
      }
      return { ok: true, json: async () => ({}) };
    });

    await window.quizLoadResults(77);

    const card = document.querySelector('#fqResultsBody .cc-weak-card');
    expect(card).not.toBeNull();
    expect(card.textContent).toContain('CRITICAL FAIL');
    expect(card.textContent).toContain('25cs303 - dwarakeshhh G');

    // Compact by default: weakness details drawer hidden until faculty clicks View Weakness
    const drawer = card.querySelector('.cc-weak-drawer');
    const toggleBtn = card.querySelector('.cc-weak-toggle-btn');
    expect(drawer).not.toBeNull();
    expect(toggleBtn).not.toBeNull();
    expect(drawer.style.display).toBe('none');
    expect(toggleBtn.textContent).toContain('View Weakness');

    window.quizToggleWeakDetails(drawer.id, toggleBtn);
    expect(drawer.style.display).toBe('block');
    expect(toggleBtn.textContent).toContain('Hide Weakness');
    expect(drawer.textContent).toContain('Binary Search');
    expect(drawer.textContent).toContain('3 missed');
    expect(drawer.textContent).toContain('Stack / LIFO');
    expect(drawer.textContent).toContain('Teaching Method');
    expect(drawer.textContent).not.toContain('Add gemini.api.key');
    expect(drawer.textContent).not.toContain('The student seems to struggle with the following concepts');
    expect(drawer.querySelectorAll('.cc-weak-concepts li')).toHaveLength(4);
  });

  it('enforces single-attempt UI, student retest request button, and assigning-faculty approval queue', async () => {
    localStorage.setItem('username', 'student1');
    localStorage.setItem('user_role', 'STUDENT');
    const quizzes = [
      {
        id: 10,
        title: 'Fresh Quiz',
        subjectName: 'OS',
        topic: 'Deadlocks',
        difficulty: 'Easy',
        durationMinutes: 10,
        passingPercentage: 50,
        attempted: false,
        canAttempt: true,
        retestStatus: 'NONE',
        assignedTeacherName: 'Dr. Alpha',
        questions: [{ id: 1, marks: 10 }],
      },
      {
        id: 11,
        title: 'Used Quiz',
        subjectName: 'DSA',
        topic: 'Stacks',
        difficulty: 'Medium',
        durationMinutes: 10,
        passingPercentage: 50,
        attempted: true,
        canAttempt: false,
        retestStatus: 'NONE',
        latestPercentage: 30.0,
        assignedTeacherName: 'Dr. Alpha',
        questions: [{ id: 2, marks: 10 }],
      },
      {
        id: 12,
        title: 'Pending Retest Quiz',
        subjectName: 'CN',
        topic: 'TCP',
        difficulty: 'Medium',
        durationMinutes: 10,
        passingPercentage: 50,
        attempted: true,
        canAttempt: false,
        retestStatus: 'PENDING',
        latestPercentage: 40.0,
        assignedTeacherName: 'Dr. Alpha',
        questions: [{ id: 3, marks: 10 }],
      },
      {
        id: 13,
        title: 'Approved Retest Quiz',
        subjectName: 'DBMS',
        topic: 'SQL',
        difficulty: 'Medium',
        durationMinutes: 10,
        passingPercentage: 50,
        attempted: true,
        canAttempt: true,
        retestStatus: 'APPROVED',
        latestPercentage: 20.0,
        assignedTeacherName: 'Dr. Alpha',
        questions: [{ id: 4, marks: 10 }],
      },
    ];
    const facultyRequests = [
      {
        id: 501,
        status: 'PENDING',
        reason: 'Reviewed binary search notes',
        requestedAt: '2026-12-17T10:30:00Z',
        student: { registerNumber: '25CS999', name: 'Retest Student' },
        quiz: { title: 'Used Quiz', section: { sectionName: 'II CSE A' } },
      },
    ];

    loadQuizModule(async (url) => {
      if (String(url).includes('/api/auth/me') || String(url).includes('/api/student/me')) {
        return { ok: true, json: async () => ({ id: 99, studentId: 99, sectionId: 5, section: { id: 5 } }) };
      }
      if (String(url).includes('/api/quizzes/section/')) {
        return { ok: true, json: async () => quizzes };
      }
      if (String(url).includes('/api/quizzes/retest-requests/faculty')) {
        return { ok: true, json: async () => facultyRequests };
      }
      return { ok: true, json: async () => ({}) };
    });

    await window.openStudentQuizModal();
    const listText = document.getElementById('sqQuizList').textContent;
    expect(listText).toContain('Play Quiz');
    expect(listText).toContain('Request Retest (Dr. Alpha)');
    expect(listText).toContain('Waiting Faculty Approval');
    expect(listText).toContain('Start Approved Retest');

    await window.quizLoadFacultyRetestRequests(false);
    expect(document.getElementById('fqRetestBadge').textContent).toBe('1');
    const facBodyText = document.getElementById('fqRetestBody').textContent;
    expect(facBodyText).toContain('25CS999 - Retest Student');
    expect(facBodyText).toContain('Accept Retest');
    expect(facBodyText).toContain('Decline');
  });
});
