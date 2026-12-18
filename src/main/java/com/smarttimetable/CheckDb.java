package com.smarttimetable;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.common.repository.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Profile("checkdb")
@Configuration
public class CheckDb {
    @Bean
    public CommandLineRunner run(UserRepository userRepo, StudentRepository studentRepo) {
        return _ -> {
            for (User u : userRepo.findAll()) {
                System.out.println("USER: " + u.getUsername() + " ID=" + u.getId());
            }
            for (Student s : studentRepo.findAll()) {
                System.out.println("STUDENT: " + s.getRegisterNumber() + " USERID=" + (s.getUser() != null ? s.getUser().getId() : "null") + " SEC=" + (s.getSection() != null ? s.getSection().getSectionName() : "null"));
            }
        };
    }
}
