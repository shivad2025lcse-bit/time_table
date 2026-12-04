package com.smarttimetable.faculty.controller;

import com.smarttimetable.admin.entity.TimeSlot;
import com.smarttimetable.advisor.entity.TimetableEntry;
import com.smarttimetable.advisor.repository.TimetableRepository;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.faculty.entity.FacultyLeave;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.faculty.repository.FacultyLeaveRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FacultyLeaveControllerTest {

    @Test
    void expiresTodaysLeaveAfterTheLastScheduledPeriodEnds() {
        TimetableRepository timetableRepository = mock(TimetableRepository.class);
        FacultyLeaveController controller = new FacultyLeaveController(
                mock(FacultyLeaveRepository.class),
                mock(TeacherRepository.class),
                mock(UserRepository.class));
        ReflectionTestUtils.setField(controller, "timetableRepository", timetableRepository);

        Teacher teacher = new Teacher();
        teacher.setId(42L);
        FacultyLeave leave = new FacultyLeave();
        leave.setTeacher(teacher);
        leave.setDate(LocalDate.now());

        TimetableEntry period = new TimetableEntry();
        period.setDay(LocalDate.now().getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH));
        period.setTimeSlot(new TimeSlot(1, "11:00 PM", "12:00 AM"));
        when(timetableRepository.findByTeacherId(42L)).thenReturn(List.of(period));

        assertThat(controller.isLeaveCancellationExpired(leave)).isTrue();
    }

    @Test
    void keepsFutureLeaveCancellableEvenWhenItsPeriodTimeHasPassed() {
        TimetableRepository timetableRepository = mock(TimetableRepository.class);
        FacultyLeaveController controller = new FacultyLeaveController(
                mock(FacultyLeaveRepository.class),
                mock(TeacherRepository.class),
                mock(UserRepository.class));
        ReflectionTestUtils.setField(controller, "timetableRepository", timetableRepository);

        Teacher teacher = new Teacher();
        teacher.setId(42L);
        FacultyLeave leave = new FacultyLeave();
        leave.setTeacher(teacher);
        leave.setDate(LocalDate.now().plusDays(1));

        assertThat(controller.isLeaveCancellationExpired(leave)).isFalse();
    }
}
