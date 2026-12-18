package com.smarttimetable.admin.service;

import com.smarttimetable.admin.dto.DashboardStatsDto;
import com.smarttimetable.admin.entity.Classroom;
import com.smarttimetable.admin.entity.Department;
import com.smarttimetable.admin.entity.Subject;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.advisor.entity.TimetableEntry;
import com.smarttimetable.admin.repository.ClassroomRepository;
import com.smarttimetable.admin.repository.DepartmentRepository;
import com.smarttimetable.admin.repository.LaboratoryRepository;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.admin.repository.SubjectRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import com.smarttimetable.faculty.service.FacultyTimetableSyncService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class DashboardService {

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private SubjectRepository subjectRepository;

    @Autowired
    private ClassroomRepository classroomRepository;

    @Autowired
    private LaboratoryRepository laboratoryRepository;

    @Autowired
    private SectionRepository sectionRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private TimetableRepository timetableRepository;

    @Autowired
    private ConflictService conflictService;

    @Autowired(required = false)
    private FacultyTimetableSyncService facultyTimetableSyncService;

    public DashboardStatsDto getDashboardStats() {
        DashboardStatsDto dto = new DashboardStatsDto();

        dto.setTotalTeachers(teacherRepository.count());
        dto.setTotalStudents(studentRepository.count());
        dto.setTotalSubjects(subjectRepository.count());
        dto.setTotalClassrooms(classroomRepository.count());
        dto.setTotalLabs(laboratoryRepository.count());
        dto.setTotalSections(sectionRepository.count());

        List<TimetableEntry> allEntries = timetableRepository.findAll();
        List<TimetableEntry> entries = facultyTimetableSyncService != null
                ? facultyTimetableSyncService.filterActiveSemesterEntries(allEntries)
                : allEntries;
        dto.setTimetableGenerated(!entries.isEmpty());

        var conflicts = conflictService.checkConflicts(entries);
        dto.setConflictsCount(conflicts.getTotalConflicts());

        // Students by department
        Map<String, Long> studentDeptMap = new HashMap<>();
        List<Department> departments = departmentRepository.findAll();
        for (Department d : departments) {
            studentDeptMap.put(d.getCode(), (long) studentRepository.findByDepartmentId(d.getId()).size());
        }
        dto.setStudentsByDepartment(studentDeptMap);

        // Faculty Workload (active-semester assigned timetable periods - single O(E) pass)
        Map<Long, Long> countByTeacherId = new HashMap<>();
        List<Teacher> teachers = teacherRepository.findAll();
        if (facultyTimetableSyncService != null) {
            for (TimetableEntry e : entries) {
                if (e == null) continue;
                for (Teacher assigned : facultyTimetableSyncService.resolveTeachersForEntry(e, teachers)) {
                    if (assigned != null && assigned.getId() != null) {
                        countByTeacherId.merge(assigned.getId(), 1L, Long::sum);
                    }
                }
            }
        } else {
            for (TimetableEntry e : entries) {
                if (e != null && e.getTeacher() != null && e.getTeacher().getId() != null) {
                    countByTeacherId.merge(e.getTeacher().getId(), 1L, Long::sum);
                }
            }
        }
        Map<String, Long> workloadMap = new HashMap<>();
        for (Teacher t : teachers) {
            long count = t.getId() != null ? countByTeacherId.getOrDefault(t.getId(), 0L) : 0L;
            String label = t.getDisplayName() != null && !t.getDisplayName().isBlank() ? t.getDisplayName() : t.getName();
            if (workloadMap.containsKey(label) && t.getEmployeeId() != null) {
                label = label + " (" + t.getEmployeeId() + ")";
            }
            workloadMap.put(label, count);
        }
        dto.setFacultyWorkload(workloadMap);

        // Classroom Utilization (active-semester assigned timetable periods)
        Map<String, Long> roomUtilMap = new HashMap<>();
        List<Classroom> classrooms = classroomRepository.findAll();
        for (Classroom c : classrooms) {
            long count = entries.stream()
                    .filter(e -> e != null && e.getClassroom() != null && Objects.equals(e.getClassroom().getId(), c.getId()))
                    .count();
            roomUtilMap.put(c.getRoomNumber(), count);
        }
        dto.setClassroomUtilization(roomUtilMap);

        // Subject Type distribution
        Map<String, Long> subjectTypeMap = new HashMap<>();
        List<Subject> subjects = subjectRepository.findAll();
        for (Subject s : subjects) {
            String typeName = s.getType() != null ? s.getType().name() : "THEORY";
            subjectTypeMap.put(typeName, subjectTypeMap.getOrDefault(typeName, 0L) + 1);
        }
        dto.setSubjectTypeDistribution(subjectTypeMap);

        return dto;
    }
}
