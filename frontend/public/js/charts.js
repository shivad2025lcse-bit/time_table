let deptChart = null;
let workloadChart = null;
let roomChart = null;
let subjectChart = null;

function buildDashboardChart(prevChart, canvasId, type, statsMap, colors, options) {
    const ctx = document.getElementById(canvasId);
    if (!ctx || !statsMap) return prevChart;
    if (prevChart) prevChart.destroy();
    return new Chart(ctx, {
        type,
        data: {
            labels: Object.keys(statsMap),
            datasets: [{ data: Object.values(statsMap), backgroundColor: colors }]
        },
        options
    });
}

window.renderDashboardCharts = function renderDashboardCharts(stats) {
    if (typeof Chart === 'undefined' || !stats) return;
    deptChart = buildDashboardChart(deptChart, 'chartStudentsDept', 'bar', stats.studentsByDepartment,
        ['#0284c7', '#38bdf8', '#818cf8', '#c084fc'], { responsive: true, plugins: { legend: { display: false } } });
    workloadChart = buildDashboardChart(workloadChart, 'chartFacultyWorkload', 'bar', stats.facultyWorkload,
        '#16a34a', { responsive: true, indexAxis: 'y', plugins: { legend: { display: false } } });
    roomChart = buildDashboardChart(roomChart, 'chartRoomUtilization', 'pie', stats.classroomUtilization,
        ['#f59e0b', '#10b981', '#6366f1', '#ec4899', '#8b5cf6'], { responsive: true });
    subjectChart = buildDashboardChart(subjectChart, 'chartSubjectDist', 'doughnut', stats.subjectTypeDistribution,
        ['#0284c7', '#9333ea', '#10b981', '#f59e0b'], { responsive: true });
};
