package com.smarttimetable.admin.service;

import com.smarttimetable.admin.dto.TimetableEntryDto;
import com.smarttimetable.admin.dto.TimetableGenerateRequest;
import com.smarttimetable.admin.dto.TimetableResponse;
import com.smarttimetable.admin.entity.Classroom;
import com.smarttimetable.faculty.entity.FacultyAvailability;
import com.smarttimetable.admin.entity.Laboratory;
import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.admin.entity.Subject;
import com.smarttimetable.admin.entity.SubjectType;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.admin.entity.TimeSlot;
import com.smarttimetable.advisor.entity.TimetableEntry;
import com.smarttimetable.admin.repository.ClassroomRepository;
import com.smarttimetable.faculty.repository.FacultyAvailabilityRepository;
import com.smarttimetable.admin.repository.LaboratoryRepository;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.admin.repository.SubjectRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.admin.repository.TimeSlotRepository;
import com.smarttimetable.advisor.repository.TimetableRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class TimetableGeneratorService {

    @Autowired
    private SubjectRepository subjectRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private SectionRepository sectionRepository;

    @Autowired
    private ClassroomRepository classroomRepository;

    @Autowired
    private LaboratoryRepository laboratoryRepository;

    @Autowired
    private TimeSlotRepository timeSlotRepository;

    @Autowired
    private FacultyAvailabilityRepository facultyAvailabilityRepository;

    @Autowired
    private TimetableRepository timetableRepository;

    @Autowired
    private ConflictService conflictService;

    private static final List<String> WORKING_DAYS = Arrays.asList(
            "Monday", "Tuesday", "Wednesday", "Thursday", "Friday"
    );

    @Transactional
    public TimetableResponse generateTimetable(TimetableGenerateRequest request) {
        if (request == null) {
            TimetableResponse errResp = new TimetableResponse();
            errResp.setSuccess(false);
            errResp.setMessage("Timetable generation request must not be null.");
            return errResp;
        }
        long startTimeMs = System.currentTimeMillis();

        // 1. Fetch & validate target resources BEFORE deleting any existing entries
        List<Section> sections = fetchSections(request);
        List<Subject> subjects = fetchSubjects(request);
        List<Teacher> teachers = teacherRepository.findAll();
        List<Classroom> classrooms = classroomRepository.findAll();
        List<Laboratory> laboratories = laboratoryRepository.findAll();
        List<TimeSlot> timeSlots = timeSlotRepository.findAll();
        List<FacultyAvailability> availabilities = facultyAvailabilityRepository.findAll();

        if (sections.isEmpty() || subjects.isEmpty() || timeSlots.isEmpty()) {
            TimetableResponse errResp = new TimetableResponse();
            errResp.setSuccess(false);
            errResp.setMessage("Insufficient data to generate timetable. Ensure sections, subjects, and time slots exist.");
            return errResp;
        }

        // 2. Clear only matching scope entries (preserving unrelated semesters/academic years)
        if (request.getSectionId() != null || !sections.isEmpty()) {
            Set<Long> targetSecIds = sections.stream().map(Section::getId).filter(Objects::nonNull).collect(Collectors.toSet());
            List<TimetableEntry> toDelete = timetableRepository.findAll().stream()
                    .filter(e -> e.getSection() != null && targetSecIds.contains(e.getSection().getId())
                            && (request.getAcademicYear() == null || Objects.equals(e.getAcademicYear(), request.getAcademicYear()))
                            && (request.getSemester() == null || e.getSemester() == null || Objects.equals(e.getSemester(), request.getSemester())))
                    .collect(Collectors.toList());
            if (!toDelete.isEmpty()) timetableRepository.deleteAll(toDelete);
        } else if (request.getAcademicYear() != null) {
            timetableRepository.deleteByAcademicYear(request.getAcademicYear());
        }

        // Build Availability lookup: teacherId_day_slotId -> available (boolean)
        Map<String, Boolean> availabilityMap = new HashMap<>();
        for (FacultyAvailability fa : availabilities) {
            if (fa.getTeacher() != null && fa.getDay() != null && fa.getTimeSlot() != null) {
                String key = fa.getTeacher().getId() + "_" + fa.getDay() + "_" + fa.getTimeSlot().getId();
                availabilityMap.put(key, fa.isAvailable());
            }
        }

        // Sort time slots by slot number
        timeSlots.sort(Comparator.comparingInt(TimeSlot::getSlotNumber));

        // State tracking matrices pre-populated with remaining existing timetable entries
        Set<String> teacherBusy = new HashSet<>();
        Set<String> roomBusy = new HashSet<>();
        Set<String> labBusy = new HashSet<>();
        Set<String> sectionBusy = new HashSet<>();
        for (TimetableEntry existingEntry : timetableRepository.findAll()) {
            if (existingEntry.getDay() == null || existingEntry.getTimeSlot() == null) continue;
            if (request.getAcademicYear() != null && existingEntry.getAcademicYear() != null
                    && !Objects.equals(existingEntry.getAcademicYear(), request.getAcademicYear())) {
                continue;
            }
            if (request.getSemester() != null && existingEntry.getSemester() != null
                    && (existingEntry.getSemester() % 2) != (request.getSemester() % 2)) {
                continue;
            }
            String slotKey = existingEntry.getDay() + "_" + existingEntry.getTimeSlot().getId();
            String af = existingEntry.getAssignedFaculty() != null ? existingEntry.getAssignedFaculty().trim() : "";
            boolean realFac = existingEntry.getTeacher() != null
                    && !"-".equals(af) && !"TBA".equalsIgnoreCase(af)
                    && !"FREE".equalsIgnoreCase(af) && !"UNASSIGNED".equalsIgnoreCase(af);
            if (realFac) teacherBusy.add(existingEntry.getTeacher().getId() + "_" + slotKey);
            if (existingEntry.getClassroom() != null) roomBusy.add(existingEntry.getClassroom().getId() + "_" + slotKey);
            if (existingEntry.getLaboratory() != null) labBusy.add(existingEntry.getLaboratory().getId() + "_" + slotKey);
            if (existingEntry.getSection() != null) sectionBusy.add(existingEntry.getSection().getId() + "_" + slotKey);
        }
        Map<String, Integer> sectionSubjectDayCount = new HashMap<>();

        List<TimetableEntry> generatedEntries = new ArrayList<>();

        // Create tasks to schedule: (Section x Subject x SessionHour)
        List<ScheduleTask> taskList = new ArrayList<>();
        for (Section sec : sections) {
            // Filter subjects matching section course & semester if applicable
            Long secDeptId = (sec.getCourse() != null && sec.getCourse().getDepartment() != null)
                    ? sec.getCourse().getDepartment().getId()
                    : null;
            List<Subject> secSubjects = subjects.stream()
                    .filter(sub -> (secDeptId == null || (sub.getDepartment() != null && Objects.equals(sub.getDepartment().getId(), secDeptId)))
                            && Objects.equals(sub.getSemester(), sec.getSemester()))
                    .collect(Collectors.toList());

            // If no matching subjects by department/semester, fallback to all subjects matching semester
            if (secSubjects.isEmpty()) {
                secSubjects = subjects.stream()
                        .filter(sub -> Objects.equals(sub.getSemester(), sec.getSemester()))
                        .collect(Collectors.toList());
            }

            for (Subject sub : secSubjects) {
                int hours = sub.getWeeklyHours() != null ? sub.getWeeklyHours() : 3;
                for (int h = 0; h < hours; h++) {
                    taskList.add(new ScheduleTask(sec, sub));
                }
            }
        }

        // Priority sort (STEP 9):
        taskList.sort((t1, t2) -> {
            boolean isLab1 = t1.subject.getType() == SubjectType.LAB || t1.subject.getType() == SubjectType.PRACTICAL;
            boolean isLab2 = t2.subject.getType() == SubjectType.LAB || t2.subject.getType() == SubjectType.PRACTICAL;
            if (isLab1 && !isLab2) return -1;
            if (!isLab1 && isLab2) return 1;
            int w1 = t1.subject.getWeeklyHours() != null ? t1.subject.getWeeklyHours() : 0;
            int w2 = t2.subject.getWeeklyHours() != null ? t2.subject.getWeeklyHours() : 0;
            return Integer.compare(w2, w1);
        });

        // Run Backtracking algorithm with bounded deadline
        long backtrackDeadline = System.currentTimeMillis() + 5000L;
        boolean success = backtrackSchedule(0, taskList, WORKING_DAYS, timeSlots, teachers, classrooms, laboratories,
                availabilityMap, teacherBusy, roomBusy, labBusy, sectionBusy, sectionSubjectDayCount, generatedEntries,
                request.getAcademicYear(), backtrackDeadline);

        if (!success) {
            greedyScheduleFallback(taskList, WORKING_DAYS, timeSlots, teachers, classrooms, laboratories,
                    availabilityMap, teacherBusy, roomBusy, labBusy, sectionBusy, sectionSubjectDayCount, generatedEntries, request.getAcademicYear());
        }

        // Save generated entries to DB
        List<TimetableEntry> savedEntries = timetableRepository.saveAll(generatedEntries);

        // Calculate statistics & response
        Set<Long> usedRooms = savedEntries.stream()
                .filter(e -> e.getClassroom() != null)
                .map(e -> e.getClassroom().getId())
                .collect(Collectors.toSet());

        Set<Long> usedLabs = savedEntries.stream()
                .filter(e -> e.getLaboratory() != null)
                .map(e -> e.getLaboratory().getId())
                .collect(Collectors.toSet());

        var conflictReport = conflictService.checkConflicts(null);

        long executionTimeMs = System.currentTimeMillis() - startTimeMs;

        TimetableResponse response = new TimetableResponse();
        response.setSuccess(true);
        response.setMessage("Timetable generated successfully!");
        response.setTotalClasses(savedEntries.size());
        response.setConflictsCount(conflictReport.getTotalConflicts());
        response.setRoomsUsed(usedRooms.size());
        response.setLabsUsed(usedLabs.size());
        response.setExecutionTimeMs(executionTimeMs);
        response.setEntries(savedEntries.stream().map(this::convertToDto).collect(Collectors.toList()));

        return response;
    }

    private boolean backtrackSchedule(
            int taskIndex,
            List<ScheduleTask> taskList,
            List<String> days,
            List<TimeSlot> slots,
            List<Teacher> teachers,
            List<Classroom> classrooms,
            List<Laboratory> laboratories,
            Map<String, Boolean> availabilityMap,
            Set<String> teacherBusy,
            Set<String> roomBusy,
            Set<String> labBusy,
            Set<String> sectionBusy,
            Map<String, Integer> sectionSubjectDayCount,
            List<TimetableEntry> generatedEntries,
            String academicYear,
            long deadlineMs
    ) {
        if (taskIndex >= taskList.size()) {
            return true;
        }
        if (System.currentTimeMillis() > deadlineMs) {
            return false;
        }

        ScheduleTask task = taskList.get(taskIndex);
        Section section = task.section;
        Subject subject = task.subject;

        Teacher teacher = subject.getAssignedTeacher();
        if (teacher == null) {
            Long subDeptId = subject.getDepartment() != null ? subject.getDepartment().getId() : null;
            teacher = teachers.stream()
                    .filter(t -> subDeptId == null || (t.getDepartment() != null && Objects.equals(t.getDepartment().getId(), subDeptId)))
                    .findFirst()
                    .orElse(teachers.isEmpty() ? null : teachers.get(0));
        }

        if (teacher == null) return false;

        boolean isLabType = subject.getType() == SubjectType.LAB || subject.getType() == SubjectType.PRACTICAL;
        int studentCount = section.getStudentCount() != null ? section.getStudentCount() : 0;

        for (String day : days) {
            String secSubDayKey = section.getId() + "_" + subject.getId() + "_" + day;
            int currentDayCount = sectionSubjectDayCount.getOrDefault(secSubDayKey, 0);
            if (currentDayCount >= 2) continue;

            for (TimeSlot slot : slots) {
                String slotKey = day + "_" + slot.getId();
                String tBusyKey = teacher.getId() + "_" + slotKey;
                String sBusyKey = section.getId() + "_" + slotKey;

                if (teacherBusy.contains(tBusyKey)) continue;
                if (sectionBusy.contains(sBusyKey)) continue;

                Boolean isAvailable = availabilityMap.get(teacher.getId() + "_" + day + "_" + slot.getId());
                if (isAvailable != null && !isAvailable) continue;

                if (isLabType) {
                    for (Laboratory lab : laboratories) {
                        String lBusyKey = lab.getId() + "_" + slotKey;
                        if (labBusy.contains(lBusyKey)) continue;
                        if (lab.getCapacity() != null && lab.getCapacity() < studentCount) continue;

                        teacherBusy.add(tBusyKey);
                        sectionBusy.add(sBusyKey);
                        labBusy.add(lBusyKey);
                        sectionSubjectDayCount.put(secSubDayKey, currentDayCount + 1);

                        TimetableEntry entry = new TimetableEntry(day, slot, subject, teacher, null, lab, section, section.getSemester(), academicYear);
                        generatedEntries.add(entry);

                        if (backtrackSchedule(taskIndex + 1, taskList, days, slots, teachers, classrooms, laboratories,
                                availabilityMap, teacherBusy, roomBusy, labBusy, sectionBusy, sectionSubjectDayCount, generatedEntries, academicYear, deadlineMs)) {
                            return true;
                        }

                        generatedEntries.remove(generatedEntries.size() - 1);
                        teacherBusy.remove(tBusyKey);
                        sectionBusy.remove(sBusyKey);
                        labBusy.remove(lBusyKey);
                        sectionSubjectDayCount.put(secSubDayKey, currentDayCount);
                    }
                } else {
                    for (Classroom room : classrooms) {
                        String rBusyKey = room.getId() + "_" + slotKey;
                        if (roomBusy.contains(rBusyKey)) continue;
                        if (room.getCapacity() != null && room.getCapacity() < studentCount) continue;

                        teacherBusy.add(tBusyKey);
                        sectionBusy.add(sBusyKey);
                        roomBusy.add(rBusyKey);
                        sectionSubjectDayCount.put(secSubDayKey, currentDayCount + 1);

                        TimetableEntry entry = new TimetableEntry(day, slot, subject, teacher, room, null, section, section.getSemester(), academicYear);
                        generatedEntries.add(entry);

                        if (backtrackSchedule(taskIndex + 1, taskList, days, slots, teachers, classrooms, laboratories,
                                availabilityMap, teacherBusy, roomBusy, labBusy, sectionBusy, sectionSubjectDayCount, generatedEntries, academicYear, deadlineMs)) {
                            return true;
                        }

                        generatedEntries.remove(generatedEntries.size() - 1);
                        teacherBusy.remove(tBusyKey);
                        sectionBusy.remove(sBusyKey);
                        roomBusy.remove(rBusyKey);
                        sectionSubjectDayCount.put(secSubDayKey, currentDayCount);
                    }
                }
            }
        }

        return false;
    }

    private static void greedyScheduleFallback(
            List<ScheduleTask> taskList,
            List<String> days,
            List<TimeSlot> slots,
            List<Teacher> teachers,
            List<Classroom> classrooms,
            List<Laboratory> laboratories,
            Map<String, Boolean> availabilityMap,
            Set<String> teacherBusy,
            Set<String> roomBusy,
            Set<String> labBusy,
            Set<String> sectionBusy,
            Map<String, Integer> sectionSubjectDayCount,
            List<TimetableEntry> generatedEntries,
            String academicYear
    ) {
        int scheduledCount = generatedEntries.size();
        for (int i = scheduledCount; i < taskList.size(); i++) {
            ScheduleTask task = taskList.get(i);
            Section section = task.section;
            Subject subject = task.subject;

            Teacher teacher = subject.getAssignedTeacher();
            if (teacher == null) {
                Long subDeptId = subject.getDepartment() != null ? subject.getDepartment().getId() : null;
                teacher = teachers.stream()
                        .filter(t -> subDeptId == null || (t.getDepartment() != null && Objects.equals(t.getDepartment().getId(), subDeptId)))
                        .findFirst()
                        .orElse(teachers.isEmpty() ? null : teachers.get(0));
            }
            if (teacher == null) continue;

            boolean isLabType = subject.getType() == SubjectType.LAB || subject.getType() == SubjectType.PRACTICAL;
            int studentCount = section.getStudentCount() != null ? section.getStudentCount() : 0;

            dayLoop:
            for (String day : days) {
                String secSubDayKey = section.getId() + "_" + subject.getId() + "_" + day;
                int currentDayCount = sectionSubjectDayCount.getOrDefault(secSubDayKey, 0);
                if (currentDayCount >= 2) continue;

                for (TimeSlot slot : slots) {
                    String slotKey = day + "_" + slot.getId();
                    String tBusyKey = teacher.getId() + "_" + slotKey;
                    String sBusyKey = section.getId() + "_" + slotKey;

                    if (teacherBusy.contains(tBusyKey) || sectionBusy.contains(sBusyKey)) continue;
                    Boolean isAvailable = availabilityMap.get(teacher.getId() + "_" + day + "_" + slot.getId());
                    if (isAvailable != null && !isAvailable) continue;

                    if (isLabType) {
                        for (Laboratory lab : laboratories) {
                            String lBusyKey = lab.getId() + "_" + slotKey;
                            if (!labBusy.contains(lBusyKey) && (lab.getCapacity() == null || lab.getCapacity() >= studentCount)) {
                                teacherBusy.add(tBusyKey);
                                sectionBusy.add(sBusyKey);
                                labBusy.add(lBusyKey);
                                sectionSubjectDayCount.put(secSubDayKey, currentDayCount + 1);
                                generatedEntries.add(new TimetableEntry(day, slot, subject, teacher, null, lab, section, section.getSemester(), academicYear));
                                break dayLoop;
                            }
                        }
                    } else {
                        for (Classroom room : classrooms) {
                            String rBusyKey = room.getId() + "_" + slotKey;
                            if (!roomBusy.contains(rBusyKey) && (room.getCapacity() == null || room.getCapacity() >= studentCount)) {
                                teacherBusy.add(tBusyKey);
                                sectionBusy.add(sBusyKey);
                                roomBusy.add(rBusyKey);
                                sectionSubjectDayCount.put(secSubDayKey, currentDayCount + 1);
                                generatedEntries.add(new TimetableEntry(day, slot, subject, teacher, room, null, section, section.getSemester(), academicYear));
                                break dayLoop;
                            }
                        }
                    }
                }
            }
        }
    }

    private List<Section> fetchSections(TimetableGenerateRequest req) {
        if (req.getSectionId() != null) {
            return sectionRepository.findById(req.getSectionId()).stream().collect(Collectors.toList());
        } else if (req.getCourseId() != null && req.getSemester() != null) {
            return sectionRepository.findByCourseIdAndSemester(req.getCourseId(), req.getSemester());
        } else if (req.getCourseId() != null) {
            return sectionRepository.findByCourseId(req.getCourseId());
        }
        return sectionRepository.findAll();
    }

    private List<Subject> fetchSubjects(TimetableGenerateRequest req) {
        if (req.getDepartmentId() != null && req.getSemester() != null) {
            return subjectRepository.findByDepartmentIdAndSemester(req.getDepartmentId(), req.getSemester());
        } else if (req.getDepartmentId() != null) {
            return subjectRepository.findByDepartmentId(req.getDepartmentId());
        } else if (req.getSemester() != null) {
            return subjectRepository.findBySemester(req.getSemester());
        }
        return subjectRepository.findAll();
    }

    public TimetableEntryDto convertToDto(TimetableEntry entry) {
        TimetableEntryDto dto = new TimetableEntryDto();
        dto.setId(entry.getId());
        dto.setDay(entry.getDay());
        if (entry.getTimeSlot() != null) {
            dto.setTimeSlotId(entry.getTimeSlot().getId());
            dto.setTimeSlotLabel(entry.getTimeSlot().getSlotLabel());
            dto.setSlotNumber(entry.getTimeSlot().getSlotNumber());
        }

        if (entry.getSubject() != null) {
            dto.setSubjectId(entry.getSubject().getId());
            dto.setSubjectCode(entry.getSubject().getSubjectCode());
            dto.setSubjectName(entry.getSubject().getSubjectName());
            dto.setSubjectType(entry.getSubject().getType() != null ? entry.getSubject().getType().name() : "THEORY");
        }

        String displayFaculty = (entry.getAssignedFaculty() != null && !entry.getAssignedFaculty().trim().isEmpty())
                ? entry.getAssignedFaculty().trim()
                : (entry.getTeacher() != null ? entry.getTeacher().getName() : "-");
        boolean unassignedDisplay = "-".equals(displayFaculty)
                || "TBA".equalsIgnoreCase(displayFaculty)
                || "UNASSIGNED".equalsIgnoreCase(displayFaculty);
        if (!unassignedDisplay && entry.getTeacher() != null) {
            dto.setTeacherId(entry.getTeacher().getId());
        }
        dto.setTeacherName(displayFaculty);

        if (entry.getClassroom() != null) {
            dto.setClassroomId(entry.getClassroom().getId());
            dto.setRoomNumber(entry.getClassroom().getRoomNumber());
        }

        if (entry.getLaboratory() != null) {
            dto.setLaboratoryId(entry.getLaboratory().getId());
            dto.setLabName(entry.getLaboratory().getLabName());
        }

        if (entry.getAssignedVenue() != null && !entry.getAssignedVenue().trim().isEmpty()) {
            if (entry.getLaboratory() != null && (dto.getLabName() == null || dto.getLabName().isBlank())) {
                dto.setLabName(entry.getAssignedVenue().trim());
            } else if (entry.getLaboratory() == null) {
                dto.setRoomNumber(entry.getAssignedVenue().trim());
            }
        }

        if (entry.getSection() != null) {
            dto.setSectionId(entry.getSection().getId());
            dto.setSectionName(entry.getSection().getSectionName());
        }
        dto.setSemester(entry.getSemester());
        dto.setAcademicYear(entry.getAcademicYear());

        return dto;
    }

    private static class ScheduleTask {
        Section section;
        Subject subject;

        ScheduleTask(Section section, Subject subject) {
            this.section = section;
            this.subject = subject;
        }
    }
}
