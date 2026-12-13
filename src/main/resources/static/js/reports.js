function exportTimetableToCSV(entries) {
    if (!entries || entries.length === 0) {
        alert("No timetable entries to export.");
        return;
    }

    const csvEsc = (val) => '"' + String(val == null ? '' : val).replace(/"/g, '""') + '"';
    let csvContent = "Day,Time Slot,Subject Code,Subject Name,Type,Teacher,Room/Lab,Section,Semester\n";

    entries.forEach(e => {
        let room = e.roomNumber || e.labName || "N/A";
        let row = [e.day, e.timeSlotLabel, e.subjectCode, e.subjectName, e.subjectType, e.teacherName, room, e.sectionName, e.semester]
            .map(csvEsc).join(",");
        csvContent += row + "\n";
    });

    const blob = new Blob([csvContent], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.setAttribute("href", url);
    link.setAttribute("download", "smart_timetable_report.csv");
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function printTimetableReport() {
    window.print();
}
