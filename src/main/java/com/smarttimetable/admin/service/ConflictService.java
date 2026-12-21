package com.smarttimetable.admin.service;

import com.smarttimetable.admin.dto.ConflictDetailDto;
import com.smarttimetable.admin.dto.ConflictReportDto;
import com.smarttimetable.common.util.AcademicYearUtils;
import com.smarttimetable.faculty.entity.FacultyAvailability;
import com.smarttimetable.faculty.repository.FacultyAvailabilityRepository;
import com.smarttimetable.faculty.service.FacultyTimetableSyncService;
import com.smarttimetable.advisor.entity.TimetableEntry;
import com.smarttimetable.advisor.repository.TimetableRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class ConflictService {

    @Autowired
    private TimetableRepository timetableRepository;

    @Autowired
    private FacultyAvailabilityRepository facultyAvailabilityRepository;

    @Autowired(required = false)
    private FacultyTimetableSyncService facultyTimetableSyncService;

    private static String safeTeacherName(TimetableEntry e) {
        if (e.getAssignedFaculty() != null) {
            String af = e.getAssignedFaculty().trim();
            if ("-".equals(af) || "FREE".equalsIgnoreCase(af) || "TBA".equalsIgnoreCase(af) || af.isEmpty()) {
                return "Unassigned";
            }
            return af;
        }
        return e.getTeacher() != null && e.getTeacher().getName() != null ? e.getTeacher().getName() : "Unassigned";
    }

    private static boolean isSharedVirtualLab(String labName) {
        if (labName == null) return false;
        String clean = labName.trim().toLowerCase(Locale.ROOT);
        return clean.contains("respective") || "library".equals(clean) || clean.startsWith("coe based");
    }

    private static String safeSectionName(TimetableEntry e) {
        return e.getSection() != null && e.getSection().getSectionName() != null ? e.getSection().getSectionName() : "Unknown";
    }

    private static String safeSlotLabel(TimetableEntry e) {
        return e.getTimeSlot() != null && e.getTimeSlot().getSlotLabel() != null ? e.getTimeSlot().getSlotLabel() : "";
    }

    public ConflictReportDto checkConflicts(List<TimetableEntry> entries) {
        if (entries == null) {
            entries = timetableRepository.findAll();
            if (facultyTimetableSyncService != null) {
                entries = facultyTimetableSyncService.filterActiveSemesterEntries(entries);
            }
        }

        ConflictReportDto report = new ConflictReportDto();
        List<ConflictDetailDto> conflictDetails = new ArrayList<>();

        Map<String, List<TimetableEntry>> teacherSlotMap = new HashMap<>();
        Map<String, List<TimetableEntry>> roomSlotMap = new HashMap<>();
        Map<String, List<TimetableEntry>> labSlotMap = new HashMap<>();
        Map<String, List<TimetableEntry>> sectionSlotMap = new HashMap<>();
        List<FacultyAvailability> allAvailabilities = facultyAvailabilityRepository.findAll();

        for (TimetableEntry e : entries) {
            if (e == null || e.getDay() == null || e.getTimeSlot() == null || e.getTimeSlot().getId() == null) {
                continue;
            }
            String normDay = e.getDay().trim().toLowerCase(Locale.ROOT);
            Integer sem = e.getSemester() != null ? e.getSemester()
                    : (e.getSection() != null ? e.getSection().getSemester() : null);
            String termParity = sem != null ? ("P" + (sem % 2)) : "P_ALL";
            String normAy = AcademicYearUtils.normalizeAcademicYear(
                    e.getAcademicYear() != null && !e.getAcademicYear().isBlank()
                            ? e.getAcademicYear()
                            : (e.getSection() != null ? e.getSection().getActiveAcademicYear() : ""));
            String termPrefix = termParity + "_" + (normAy.isEmpty() ? "AY_ALL" : normAy) + "_";
            String slotKey = termPrefix + normDay + "_" + e.getTimeSlot().getId();

            String af = e.getAssignedFaculty() != null ? e.getAssignedFaculty().trim() : "";
            boolean realTeacher = e.getTeacher() != null
                    && !"-".equals(af) && !"TBA".equalsIgnoreCase(af)
                    && !"FREE".equalsIgnoreCase(af) && !"UNASSIGNED".equalsIgnoreCase(af);

            if (realTeacher) {
                String key = "T_" + e.getTeacher().getId() + "_" + slotKey;
                teacherSlotMap.computeIfAbsent(key, _ -> new ArrayList<>()).add(e);
            }

            if (e.getClassroom() != null) {
                String key = "R_" + e.getClassroom().getId() + "_" + slotKey;
                roomSlotMap.computeIfAbsent(key, _ -> new ArrayList<>()).add(e);
            }

            if (e.getLaboratory() != null && !isSharedVirtualLab(e.getLaboratory().getLabName())) {
                String key = "L_" + e.getLaboratory().getId() + "_" + slotKey;
                labSlotMap.computeIfAbsent(key, _ -> new ArrayList<>()).add(e);
            }

            if (e.getSection() != null) {
                String key = "S_" + e.getSection().getId() + "_" + slotKey;
                sectionSlotMap.computeIfAbsent(key, _ -> new ArrayList<>()).add(e);
            }

            if (realTeacher) {
                boolean unavailable = allAvailabilities.stream().anyMatch(fa ->
                        fa.getTeacher() != null
                                && Objects.equals(fa.getTeacher().getId(), e.getTeacher().getId())
                                && fa.getDay() != null && fa.getDay().trim().equalsIgnoreCase(e.getDay().trim())
                                && fa.getTimeSlot() != null && Objects.equals(fa.getTimeSlot().getId(), e.getTimeSlot().getId())
                                && !fa.isAvailable());
                if (unavailable) {
                    report.setAvailabilityConflictsCount(report.getAvailabilityConflictsCount() + 1);
                    String venue = e.getClassroom() != null ? e.getClassroom().getRoomNumber()
                            : (e.getLaboratory() != null ? e.getLaboratory().getLabName() : "N/A");
                    conflictDetails.add(new ConflictDetailDto(
                            "AVAILABILITY_CONFLICT",
                            "Teacher " + safeTeacherName(e) + " is marked unavailable on " + e.getDay() + " (" + safeSlotLabel(e) + ")",
                            "HIGH",
                            safeTeacherName(e),
                            venue,
                            safeSectionName(e),
                            safeSlotLabel(e),
                            e.getDay()
                    ));
                }
            }

            if (e.getSection() != null && e.getSection().getStudentCount() != null) {
                int students = e.getSection().getStudentCount();
                if (e.getClassroom() != null && e.getClassroom().getCapacity() != null && students > e.getClassroom().getCapacity()) {
                    report.setCapacityConflictsCount(report.getCapacityConflictsCount() + 1);
                    conflictDetails.add(new ConflictDetailDto(
                            "CAPACITY_CONFLICT",
                            "Section " + safeSectionName(e) + " (" + students + " students) exceeds Classroom " + e.getClassroom().getRoomNumber() + " capacity (" + e.getClassroom().getCapacity() + ")",
                            "MEDIUM",
                            safeTeacherName(e),
                            e.getClassroom().getRoomNumber(),
                            safeSectionName(e),
                            safeSlotLabel(e),
                            e.getDay()
                    ));
                } else if (e.getLaboratory() != null && e.getLaboratory().getCapacity() != null && students > e.getLaboratory().getCapacity()) {
                    report.setCapacityConflictsCount(report.getCapacityConflictsCount() + 1);
                    conflictDetails.add(new ConflictDetailDto(
                            "CAPACITY_CONFLICT",
                            "Section " + safeSectionName(e) + " (" + students + " students) exceeds Lab " + e.getLaboratory().getLabName() + " capacity (" + e.getLaboratory().getCapacity() + ")",
                            "MEDIUM",
                            safeTeacherName(e),
                            e.getLaboratory().getLabName(),
                            safeSectionName(e),
                            safeSlotLabel(e),
                            e.getDay()
                    ));
                }
            }
        }

        for (Map.Entry<String, List<TimetableEntry>> entry : teacherSlotMap.entrySet()) {
            if (entry.getValue().size() > 1) {
                TimetableEntry e1 = entry.getValue().get(0);
                report.setTeacherConflictsCount(report.getTeacherConflictsCount() + (entry.getValue().size() - 1));
                conflictDetails.add(new ConflictDetailDto(
                        "TEACHER_CONFLICT",
                        "Teacher " + safeTeacherName(e1) + " is assigned to multiple classes simultaneously on " + e1.getDay() + " (" + safeSlotLabel(e1) + ")",
                        "HIGH",
                        safeTeacherName(e1),
                        "N/A",
                        safeSectionName(e1),
                        safeSlotLabel(e1),
                        e1.getDay()
                ));
            }
        }

        for (Map.Entry<String, List<TimetableEntry>> entry : roomSlotMap.entrySet()) {
            if (entry.getValue().size() > 1) {
                TimetableEntry e1 = entry.getValue().get(0);
                report.setRoomConflictsCount(report.getRoomConflictsCount() + (entry.getValue().size() - 1));
                conflictDetails.add(new ConflictDetailDto(
                        "ROOM_CONFLICT",
                        "Room " + e1.getClassroom().getRoomNumber() + " is assigned to multiple classes simultaneously on " + e1.getDay() + " (" + safeSlotLabel(e1) + ")",
                        "HIGH",
                        safeTeacherName(e1),
                        e1.getClassroom().getRoomNumber(),
                        safeSectionName(e1),
                        safeSlotLabel(e1),
                        e1.getDay()
                ));
            }
        }

        for (Map.Entry<String, List<TimetableEntry>> entry : labSlotMap.entrySet()) {
            if (entry.getValue().size() > 1) {
                TimetableEntry e1 = entry.getValue().get(0);
                report.setLabConflictsCount(report.getLabConflictsCount() + (entry.getValue().size() - 1));
                conflictDetails.add(new ConflictDetailDto(
                        "LAB_CONFLICT",
                        "Laboratory " + e1.getLaboratory().getLabName() + " is assigned to multiple classes simultaneously on " + e1.getDay() + " (" + safeSlotLabel(e1) + ")",
                        "HIGH",
                        safeTeacherName(e1),
                        e1.getLaboratory().getLabName(),
                        safeSectionName(e1),
                        safeSlotLabel(e1),
                        e1.getDay()
                ));
            }
        }

        for (Map.Entry<String, List<TimetableEntry>> entry : sectionSlotMap.entrySet()) {
            if (entry.getValue().size() > 1) {
                TimetableEntry e1 = entry.getValue().get(0);
                report.setSectionConflictsCount(report.getSectionConflictsCount() + (entry.getValue().size() - 1));
                conflictDetails.add(new ConflictDetailDto(
                        "SECTION_CONFLICT",
                        "Section " + safeSectionName(e1) + " is scheduled for multiple subjects simultaneously on " + e1.getDay() + " (" + safeSlotLabel(e1) + ")",
                        "HIGH",
                        safeTeacherName(e1),
                        "N/A",
                        safeSectionName(e1),
                        safeSlotLabel(e1),
                        e1.getDay()
                ));
            }
        }

        report.setConflicts(conflictDetails);
        report.setValid(conflictDetails.isEmpty());
        return report;
    }
}
