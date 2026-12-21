package com.smarttimetable;
import com.smarttimetable.student.entity.Student;
import com.smarttimetable.common.entity.User;
import com.smarttimetable.student.repository.StudentRepository;
import com.smarttimetable.common.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Profile("checkdb")
@Configuration
public class CheckDb {
    private static final Logger log = LoggerFactory.getLogger(CheckDb.class);

    @Bean
    public static CommandLineRunner run(UserRepository userRepo, StudentRepository studentRepo) {
        return ignored -> {
            for (User u : userRepo.findAll()) {
                log.info("USER: {} ID={}", u.getUsername(), u.getId());
            }
            for (Student s : studentRepo.findAll()) {
                log.info("STUDENT: {} USERID={} SEC={}",
                        s.getRegisterNumber(),
                        s.getUser() != null ? s.getUser().getId() : "null",
                        s.getSection() != null ? s.getSection().getSectionName() : "null");
            }
        };
    }
}
