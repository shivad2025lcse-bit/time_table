package com.smarttimetable.faculty.entity;


import com.smarttimetable.admin.entity.Department;
import com.smarttimetable.common.entity.User;
import jakarta.persistence.*;

@Entity
@Table(name = "teachers")
public class Teacher {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "employee_id", unique = true, nullable = false)
    private String employeeId;

    @Column(name = "first_name", nullable = false)
    private String firstName;

    @Column(name = "last_name")
    private String lastName;

    @Column(name = "designation")
    private String designation;

    @Column(name = "personal_email")
    private String personalEmail;

    @Column(name = "college_email", nullable = false)
    private String collegeEmail;

    @Column(name = "display_name")
    private String displayName;

    @Column(name = "class_advisor_for")
    private String classAdvisorFor;

    @Column(name = "tutor_for")
    private String tutorFor;

    @Column(name = "phone_1")
    private String phone1;

    @Column(name = "phone_2")
    private String phone2;

    @Column(name = "subject_handling")
    private String subjectHandling;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    @OneToOne(fetch = FetchType.EAGER, cascade = {CascadeType.MERGE, CascadeType.REFRESH})
    @JoinColumn(name = "user_id")
    private User user;

    public Teacher() {}

    public Teacher(String employeeId, String firstName, String lastName, String personalEmail, String collegeEmail, String phone1, String phone2, String subjectHandling, Department department, User user) {
        this.employeeId = employeeId;
        this.firstName = firstName;
        this.lastName = lastName;
        this.personalEmail = personalEmail;
        this.collegeEmail = collegeEmail;
        this.phone1 = phone1;
        this.phone2 = phone2;
        this.subjectHandling = subjectHandling;
        this.department = department;
        this.user = user;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }

    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }

    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }

    public String getDesignation() { return designation; }
    public void setDesignation(String designation) { this.designation = designation; }

    public String getName() {
        String fn = firstName != null ? firstName.trim() : "";
        String ln = (lastName != null && !lastName.trim().equals(".")) ? lastName.trim() : "";
        return (fn + (ln.isEmpty() ? "" : " " + ln)).trim();
    }
    
    public String getPersonalEmail() { return personalEmail; }
    public void setPersonalEmail(String personalEmail) { this.personalEmail = personalEmail; }

    public String getCollegeEmail() { return collegeEmail; }
    public void setCollegeEmail(String collegeEmail) { this.collegeEmail = collegeEmail; }

    public String getPhone1() { return phone1; }
    public void setPhone1(String phone1) { this.phone1 = phone1; }

    public String getPhone2() { return phone2; }
    public void setPhone2(String phone2) { this.phone2 = phone2; }

    public String getSubjectHandling() { return subjectHandling; }
    public void setSubjectHandling(String subjectHandling) { this.subjectHandling = subjectHandling; }

    public Department getDepartment() { return department; }
    public void setDepartment(Department department) { this.department = department; }

    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }

    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }

    public String getClassAdvisorFor() { return classAdvisorFor; }
    public void setClassAdvisorFor(String classAdvisorFor) { this.classAdvisorFor = classAdvisorFor; }

    public String getTutorFor() { return tutorFor; }
    public void setTutorFor(String tutorFor) { this.tutorFor = tutorFor; }
}
