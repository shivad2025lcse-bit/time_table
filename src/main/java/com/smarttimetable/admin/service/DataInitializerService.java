package com.smarttimetable.admin.service;

import com.smarttimetable.admin.entity.AcademicYear;
import com.smarttimetable.admin.entity.Classroom;
import com.smarttimetable.admin.entity.Course;
import com.smarttimetable.admin.entity.Department;
import com.smarttimetable.faculty.entity.FacultyAvailability;
import com.smarttimetable.admin.entity.Laboratory;
import com.smarttimetable.common.entity.Role;
import com.smarttimetable.advisor.entity.Section;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.admin.entity.Subject;
import com.smarttimetable.admin.entity.SubjectType;
import com.smarttimetable.faculty.entity.Teacher;
import com.smarttimetable.admin.entity.TimeSlot;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.admin.repository.AcademicYearRepository;
import com.smarttimetable.admin.repository.ClassroomRepository;
import com.smarttimetable.admin.repository.CourseRepository;
import com.smarttimetable.admin.repository.DepartmentRepository;
import com.smarttimetable.faculty.repository.FacultyAvailabilityRepository;
import com.smarttimetable.admin.repository.LaboratoryRepository;
import com.smarttimetable.advisor.repository.SectionRepository;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.admin.repository.SubjectRepository;
import com.smarttimetable.faculty.repository.TeacherRepository;
import com.smarttimetable.admin.repository.TimeSlotRepository;
import com.smarttimetable.common.repository.UserRepository;
import com.smarttimetable.common.util.IndianDegreeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

@Service
public class DataInitializerService implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializerService.class);

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private CourseRepository courseRepository;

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
    private TimeSlotRepository timeSlotRepository;

    @Autowired
    private FacultyAvailabilityRepository facultyAvailabilityRepository;

    @Autowired
    private AcademicYearRepository academicYearRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) throws Exception {
        if (userRepository.count() > 0) {
            IndianDegreeUtils.migrateLegacyCourses(courseRepository, sectionRepository, studentRepository);
            return; // Data already initialized
        }

        try {
            log.info(">>> INITIALIZING SRI ESHWAR COLLEGE OF ENGINEERING TIME TABLE GENERATOR DEMO DATA...");

            // 1. Create Users
            userRepository.save(new User("shiva25012007", passwordEncoder.encode("password123"), "password123", Role.ROLE_ADMIN, "admin@sece.ac.in", true));
            User facultyUser1 = userRepository.save(new User("fkeerj012345", passwordEncoder.encode("keerj012345"), "keerj012345", Role.ROLE_FACULTY, "faculty1@sece.ac.in", true));
            User facultyUser2 = userRepository.save(new User("fsarae012345", passwordEncoder.encode("sarae012345"), "sarae012345", Role.ROLE_FACULTY, "faculty2@sece.ac.in", true));
            User facultyUser3 = userRepository.save(new User("fmurun012345", passwordEncoder.encode("murun012345"), "murun012345", Role.ROLE_FACULTY, "murugavelli@sece.ac.in", true));
            User facultyUser4 = userRepository.save(new User("fharis012345", passwordEncoder.encode("haris012345"), "haris012345", Role.ROLE_FACULTY, "harikarthick@sece.ac.in", true));
            User facultyUser5 = userRepository.save(new User("fkartm012345", passwordEncoder.encode("kartm012345"), "kartm012345", Role.ROLE_FACULTY, "karthickraja@sece.ac.in", true));
            User facultyUser6 = userRepository.save(new User("fsaran012345", passwordEncoder.encode("saran012345"), "saran012345", Role.ROLE_FACULTY, "n.saranya@sece.ac.in", true));
            User facultyUser7 = userRepository.save(new User("fanant012345", passwordEncoder.encode("anant012345"), "anant012345", Role.ROLE_FACULTY, "s.ananthi@sece.ac.in", true));
            User facultyUser8 = userRepository.save(new User("fparth012345", passwordEncoder.encode("parth012345"), "parth012345", Role.ROLE_FACULTY, "v.parthipan@sece.ac.in", true));
            User facultyUser9 = userRepository.save(new User("fanand012345", passwordEncoder.encode("anand012345"), "anand012345", Role.ROLE_FACULTY, "a.anandaraj@sece.ac.in", true));
            User facultyUser10 = userRepository.save(new User("fsarfa012345", passwordEncoder.encode("sarfa012345"), "sarfa012345", Role.ROLE_FACULTY, "a.sarfaraz@sece.ac.in", true));
        User facultyUser11 = userRepository.save(new User("fsures012345", passwordEncoder.encode("sures012345"), "sures012345", Role.ROLE_FACULTY, "r.k.suresh@sece.ac.in", true));
        userRepository.save(new User("smithp012345", passwordEncoder.encode("mithp012345"), "mithp012345", Role.ROLE_STUDENT, "student@sece.ac.in", true));

        // 2. Create Academic Year
        academicYearRepository.save(new AcademicYear("2026-2027", true));

        // 3. Create Departments: CSE, IT, AI & DS, AI & ML, ECE, EEE, MECH, CIVIL
        Department cseDept = departmentRepository.save(new Department("CSE", "Computer Science & Engineering"));
        Department itDept = departmentRepository.save(new Department("IT", "Information Technology"));
        Department aidsDept = departmentRepository.save(new Department("AI & DS", "Artificial Intelligence & Data Science"));
        Department aimlDept = departmentRepository.save(new Department("AI & ML", "Artificial Intelligence & Machine Learning"));
        Department eceDept = departmentRepository.save(new Department("ECE", "Electronics & Communication Engineering"));
        Department eeeDept = departmentRepository.save(new Department("EEE", "Electrical & Electronics Engineering"));
        Department mechDept = departmentRepository.save(new Department("MECH", "Mechanical Engineering"));
        Department civilDept = departmentRepository.save(new Department("CIVIL", "Civil Engineering"));

        // 4. Create Courses (Indian B.E. vs B.Tech. classification)
        Course cseCourse = courseRepository.save(new Course("BE-CSE", "B.E. Computer Science and Engineering", cseDept));
        Course itCourse = courseRepository.save(new Course("BTECH-IT", "B.Tech. Information Technology", itDept));
        Course aidsCourse = courseRepository.save(new Course("BTECH-AIDS", "B.Tech. Artificial Intelligence & Data Science", aidsDept));
        Course aimlCourse = courseRepository.save(new Course("BE-AIML", "B.E. CSE (Artificial Intelligence & Machine Learning)", aimlDept));
        courseRepository.save(new Course("BE-ECE", "B.E. Electronics and Communication Engineering", eceDept));
        courseRepository.save(new Course("BE-EEE", "B.E. Electrical and Electronics Engineering", eeeDept));
        courseRepository.save(new Course("BE-MECH", "B.E. Mechanical Engineering", mechDept));
        courseRepository.save(new Course("BE-CIVIL", "B.E. Civil Engineering", civilDept));
        Course meCseCourse = courseRepository.save(new Course("ME-CSE", "M.E. Computer Science and Engineering", cseDept));

        // 5. Create Teachers
        Teacher t1 = teacherRepository.save(new Teacher("EMP_CSE_01", "Karthick", "R", "r.karthick.personal@gmail.com", "r.karthick@sece.ac.in", "9876543210", "", "Design and Analysis of Algorithms", cseDept, facultyUser1));
        t1.setDisplayName("Mr.R.Karthick, AP/CSE");

        Teacher t2 = teacherRepository.save(new Teacher("EMP_CSE_02", "Saranya", "E", "saranya.e.personal@gmail.com", "e.saranya@sece.ac.in", "9876543211", "", "Database Management Systems", cseDept, facultyUser2));
        t2.setDisplayName("Ms.E.Saranya, AP/CSE");

        Teacher t3 = teacherRepository.save(new Teacher("EMP_MATH_01", "Murugavelli", "N", "muruga.personal@gmail.com", "murugavelli@sece.ac.in", "9876543212", "", "Discrete Mathematics", cseDept, facultyUser3));
        t3.setDisplayName("Dr.N.Murugavelli, AP/Maths");

        Teacher t4 = teacherRepository.save(new Teacher("EMP_CSE_03", "Harikarthick", "S.K.", "hari.personal@gmail.com", "harikarthick@sece.ac.in", "9876543213", "", "Software Engineering", cseDept, facultyUser4));
        t4.setDisplayName("Dr.S.K.Harikarthick, ASP/CSE");

        Teacher t5 = teacherRepository.save(new Teacher("EMP_CSE_04", "Karthickraja", "M", "karthickraja.personal@gmail.com", "karthickraja@sece.ac.in", "9876543214", "", "Java Programming", cseDept, facultyUser5));
        t5.setDisplayName("Mr.M.Karthickraja, AP/CSE");

        Teacher t6 = teacherRepository.save(new Teacher("EMP_CSE_05", "Saranya", "N", "n.saranya.personal@gmail.com", "n.saranya@sece.ac.in", "9876543215", "", "Artificial Intelligence", cseDept, facultyUser6));
        t6.setDisplayName("Dr.N.Saranya, AP/CSE");

        Teacher t7 = teacherRepository.save(new Teacher("EMP_CSE_06", "Ananthi", "S", "s.ananthi.personal@gmail.com", "s.ananthi@sece.ac.in", "9876543216", "", "Project Work", cseDept, facultyUser7));
        t7.setDisplayName("Dr.S.Ananthi, AP/CSE");
        t7.setClassAdvisorFor("II M.E. CSE");

        Teacher t8 = teacherRepository.save(new Teacher("EMP_ECE_01", "Parthipan", "V", "v.parthipan.personal@gmail.com", "v.parthipan@sece.ac.in", "9876543217", "", "Internet of Things", eceDept, facultyUser8));
        t8.setDisplayName("Mr.V.Parthipan, AP/ECE");

        Teacher t9 = teacherRepository.save(new Teacher("EMP_CSE_07", "Anandaraj", "A", "a.anandaraj.personal@gmail.com", "a.anandaraj@sece.ac.in", "9876543218", "", "Data Visualization Techniques", cseDept, facultyUser9));
        t9.setDisplayName("Dr.A.Anandaraj, AP/CSE");

        Teacher t10 = teacherRepository.save(new Teacher("EMP_CSE_08", "Sarfaraz Ahmed", "A", "a.sarfaraz.personal@gmail.com", "a.sarfaraz@sece.ac.in", "9876543219", "", "Big Data Analytics", cseDept, facultyUser10));
        t10.setDisplayName("Dr.A.Sarfaraz Ahmed, AP/CSE");

        Teacher t11 = teacherRepository.save(new Teacher("EMP_MECH_01", "Suresh", "R.K.", "r.k.suresh.personal@gmail.com", "r.k.suresh@sece.ac.in", "9876543220", "", "Total Quality Management", cseDept, facultyUser11));
        t11.setDisplayName("Dr.R.K.Suresh, Prof/MECH");

        Teacher tPlacement = teacherRepository.save(new Teacher("EMP_PLACE_01", "Placement", "Team", "placement@gmail.com", "placement@sece.ac.in", "9876543299", "", "Advanced Logical Thinking", cseDept, null));
        tPlacement.setDisplayName("Placement Team");

        // 6. Create Venues / Classrooms & Labs
        classroomRepository.save(new Classroom("SF 04", "Main Academic Block", 61, "THEORY"));
        classroomRepository.save(new Classroom("SF 05", "Main Academic Block", 60, "THEORY"));

        laboratoryRepository.save(new Laboratory("Full Stack Lab", "CS Block 2nd Floor", 65, "COMPUTER_LAB"));
        laboratoryRepository.save(new Laboratory("Intel AI Lab", "CS Block 3rd Floor", 65, "COMPUTER_LAB"));
        laboratoryRepository.save(new Laboratory("Cloud & DevOps Lab", "CS Block 2nd Floor", 65, "COMPUTER_LAB"));

        // 7. Create Section II CSE C
        sectionRepository.save(new Section("II CSE C", cseCourse, 3, 61));
        sectionRepository.save(new Section("II CSE A", cseCourse, 3, 60));
        sectionRepository.save(new Section("II IT A", itCourse, 3, 60));
        sectionRepository.save(new Section("II AI&DS A", aidsCourse, 3, 60));
        sectionRepository.save(new Section("II AI&ML A", aimlCourse, 3, 60));
        sectionRepository.save(new Section("II M.E. CSE", meCseCourse, 3, 30));

        // 8. No default students — roster starts empty; Admin/Faculty can add students from the UI.

        // 9. Create Subjects
        subjectRepository.save(new Subject("U23MA204", "Discrete Mathematics (DM)", cseDept, t3, 3, 4, 4, SubjectType.THEORY));
        subjectRepository.save(new Subject("U23CS403", "Design and Analysis of Algorithms (DAA)", cseDept, t1, 3, 3, 4, SubjectType.THEORY));
        subjectRepository.save(new Subject("U23CS404", "Database Management Systems (DBMS)", cseDept, t2, 3, 3, 3, SubjectType.THEORY));
        subjectRepository.save(new Subject("U23IT481", "Software Engineering (SE)", cseDept, t4, 3, 3, 5, SubjectType.THEORY));
        subjectRepository.save(new Subject("U23CS491", "Java Programming (JAVA)", cseDept, t5, 3, 4, 5, SubjectType.THEORY));
        subjectRepository.save(new Subject("U23AM495", "AI & Machine Learning (AIML)", cseDept, t6, 3, 4, 6, SubjectType.THEORY));

        subjectRepository.save(new Subject("U23CS453", "DAA Laboratory", cseDept, t1, 3, 2, 4, SubjectType.LAB));
        subjectRepository.save(new Subject("U23CS454", "DBMS Laboratory", cseDept, t2, 3, 1, 2, SubjectType.LAB));
        subjectRepository.save(new Subject("U23IT481-LAB", "SE Laboratory", cseDept, t4, 3, 1, 2, SubjectType.LAB));
        subjectRepository.save(new Subject("U23CS491-LAB", "Java Laboratory", cseDept, t5, 3, 1, 2, SubjectType.LAB));
        subjectRepository.save(new Subject("U23AM495-LAB", "AIML Laboratory", cseDept, t6, 3, 1, 2, SubjectType.LAB));

        subjectRepository.save(new Subject("U23EM753", "Advanced Logical Thinking (ALT) - Placement Team", cseDept, tPlacement, 3, 1, 2, SubjectType.THEORY));
        subjectRepository.save(new Subject("SS01", "Soft Skills (SS)", cseDept, t1, 3, 1, 1, SubjectType.THEORY));
        subjectRepository.save(new Subject("UHV01", "Universal Human Values (UHV)", cseDept, t2, 3, 1, 1, SubjectType.THEORY));
        subjectRepository.save(new Subject("LIB01", "Library Hour", cseDept, t1, 3, 0, 1, SubjectType.THEORY));
        subjectRepository.save(new Subject("COE01", "Center of Excellence (COE)", cseDept, t1, 3, 0, 2, SubjectType.PROJECT));
        subjectRepository.save(new Subject("TWM01", "Teamwork & Management (TWM)", cseDept, t2, 3, 0, 1, SubjectType.THEORY));
        subjectRepository.save(new Subject("JAVA-PROJ", "Java Project", cseDept, t5, 3, 1, 2, SubjectType.PROJECT));
        subjectRepository.save(new Subject("AIML-PROJ", "AIML Project", cseDept, t6, 3, 1, 2, SubjectType.PROJECT));
        subjectRepository.save(new Subject("P23CS602", "Project Work - Phase I (PW)", cseDept, t7, 3, 1, 14, SubjectType.PROJECT));

        // 10. Create Exact Time Slots (08:40 AM to 04:10 PM)
        TimeSlot slot1 = timeSlotRepository.save(new TimeSlot(1, "08:40 AM", "09:40 AM"));
        TimeSlot slot2 = timeSlotRepository.save(new TimeSlot(2, "09:40 AM", "10:40 AM"));
        TimeSlot slot3 = timeSlotRepository.save(new TimeSlot(3, "11:00 AM", "12:00 PM"));
        TimeSlot slot4 = timeSlotRepository.save(new TimeSlot(4, "12:00 PM", "01:00 PM"));
        TimeSlot slot5 = timeSlotRepository.save(new TimeSlot(5, "01:40 PM", "02:30 PM"));
        TimeSlot slot6 = timeSlotRepository.save(new TimeSlot(6, "02:30 PM", "03:20 PM"));
        TimeSlot slot7 = timeSlotRepository.save(new TimeSlot(7, "03:20 PM", "04:10 PM"));

        // 11. Create Faculty Availability for 6 Working Days
        List<Teacher> teachers = Arrays.asList(t1, t2, t3, t4, t5, t6, t7, t8, t9, t10, t11, tPlacement);
        List<String> days = Arrays.asList("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday");
        List<TimeSlot> slots = Arrays.asList(slot1, slot2, slot3, slot4, slot5, slot6, slot7);

        for (Teacher t : teachers) {
            for (String day : days) {
                for (TimeSlot ts : slots) {
                    facultyAvailabilityRepository.save(new FacultyAvailability(t, day, ts, true));
                }
            }
        }


        // 12. Ensure default II CSE sections exist for seed students
        Section secA = sectionRepository.findBySectionName("II CSE A").orElseGet(() -> sectionRepository.save(new Section("II CSE A", cseCourse, 3, 60)));
        Section secB = sectionRepository.findBySectionName("II CSE B").orElseGet(() -> sectionRepository.save(new Section("II CSE B", cseCourse, 3, 60)));
        Section secC = sectionRepository.findBySectionName("II CSE C").orElseGet(() -> sectionRepository.save(new Section("II CSE C", cseCourse, 3, 60)));
        Section secD = sectionRepository.findBySectionName("II CSE D").orElseGet(() -> sectionRepository.save(new Section("II CSE D", cseCourse, 3, 60)));

        // Create Student Users
        createTestStudent("studenta", "studentA", "A", "studenta@sece.ac.in", cseDept, cseCourse, secA);
        createTestStudent("studentb", "studentB", "B", "studentb@sece.ac.in", cseDept, cseCourse, secB);
        createTestStudent("studentc", "studentC", "C", "studentc@sece.ac.in", cseDept, cseCourse, secC);
        createTestStudent("studentd", "studentD", "D", "studentd@sece.ac.in", cseDept, cseCourse, secD);

            log.info(">>> SRI ESHWAR COLLEGE TIME TABLE GENERATOR INITIALIZATION COMPLETED!");
        } catch (Exception e) {
            log.error(">>> ERROR DURING DATA INITIALIZATION: {}", e.getMessage());
            log.error(">>> Application is still running. Data initialization can be retried or done manually.");
        }
    }

    private void createTestStudent(String username, String firstName, String lastName, String email, Department dept, Course course, Section section) {
        if (!userRepository.existsByUsername(username)) {
            User u = new User(username, passwordEncoder.encode("student123"), "student123", Role.ROLE_STUDENT, email, true);
            u = userRepository.save(u);
            studentRepository.save(new Student(username.toUpperCase(Locale.ROOT), firstName, lastName, email, email, dept, course, section, 3, u));
        }
    }
}

