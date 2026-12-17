// @vitest-environment jsdom
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { afterEach, describe, expect, it, vi } from 'vitest';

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
  window.bootstrap = {
    Tab: class { show() {} },
    Modal: { getOrCreateInstance: () => ({ show() {}, hide() {} }) },
  };
  globalThis.bootstrap = window.bootstrap;

  const quizJs = fs.readFileSync(path.resolve(__dirname, '../public/js/quiz.js'), 'utf8');
  vm.runInThisContext(quizJs, { filename: 'quiz.js' });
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
});
