package com.smarttimetable.faculty.service;

import com.smarttimetable.faculty.entity.FacultyAvailability;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.admin.entity.TimeSlot;
import com.smarttimetable.faculty.repository.FacultyAvailabilityRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.admin.repository.TimeSlotRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class FacultyAvailabilityService {

    @Autowired
    private FacultyAvailabilityRepository facultyAvailabilityRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private TimeSlotRepository timeSlotRepository;

    public List<FacultyAvailability> getAllAvailabilities() {
        return facultyAvailabilityRepository.findAll();
    }

    public List<FacultyAvailability> getByTeacherId(Long teacherId) {
        return facultyAvailabilityRepository.findByTeacherId(teacherId);
    }

    private static String normalizeDayName(String day) {
        if (day == null || day.isBlank()) return "";
        String d = day.trim();
        return d.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + d.substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    public FacultyAvailability updateAvailability(Long teacherId, String day, Long timeSlotId, boolean available) {
        String normDay = normalizeDayName(day);
        if (normDay.isEmpty()) {
            throw new IllegalArgumentException("Day is required.");
        }
        Optional<FacultyAvailability> opt = facultyAvailabilityRepository.findByTeacherId(teacherId).stream()
                .filter(a -> a.getDay() != null && a.getDay().trim().equalsIgnoreCase(normDay)
                        && a.getTimeSlot() != null && timeSlotId.equals(a.getTimeSlot().getId()))
                .findFirst();
        FacultyAvailability fa;
        if (opt.isPresent()) {
            fa = opt.get();
            fa.setDay(normDay);
            fa.setAvailable(available);
        } else {
            Teacher teacher = teacherRepository.findById(teacherId)
                    .orElseThrow(() -> new IllegalArgumentException("Teacher not found"));
            TimeSlot timeSlot = timeSlotRepository.findById(timeSlotId)
                    .orElseThrow(() -> new IllegalArgumentException("TimeSlot not found"));

            fa = new FacultyAvailability(teacher, normDay, timeSlot, available);
        }
        return facultyAvailabilityRepository.save(fa);
    }
}
