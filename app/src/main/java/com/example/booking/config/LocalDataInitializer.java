package com.example.booking.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Component
@Profile({"local", "demo"})
public class LocalDataInitializer implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final Environment environment;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public LocalDataInitializer(JdbcTemplate jdbc, Environment environment) {
        this.jdbc = jdbc;
        this.environment = environment;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        // 초기 관리자와 직원 계정 생성
        seedUser("admin", "총무 관리자", "ADMIN", "SEED_ADMIN_PASSWORD");
        for (int i = 1; i <= 3; i++) {
            String username = "test%02d".formatted(i);
            String name = "직원 " + i;
            // 기존 직원 테스트 아이디 변경
            jdbc.update("""
                    UPDATE users old_user
                    LEFT JOIN users new_user ON new_user.username = ?
                    SET old_user.username = ?
                    WHERE old_user.username = ? AND old_user.name = ?
                      AND old_user.role = 'USER' AND new_user.id IS NULL
                    """, username, username, "employee%02d".formatted(i), name);
            seedUser(username, name, "USER", "SEED_USER_PASSWORD");
        }

        // 빈 자원 목록에 시연 데이터 등록
        if (jdbc.queryForObject("SELECT COUNT(*) FROM resources", Long.class) == 0) {
            seedRooms();
            seedEquipment();
        }
    }

    private void seedUser(String username, String name, String role, String passwordKey) {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE username = ?", Long.class, username) > 0) {
            return;
        }
        String password = environment.getProperty(passwordKey);
        if (!StringUtils.hasText(password)) {
            throw new IllegalStateException(passwordKey + " 환경변수를 설정하세요.");
        }
        jdbc.update("INSERT INTO users (username, name, role, password) VALUES (?, ?, ?, ?)",
                username, name, role, encoder.encode(password));
    }

    private void seedRooms() {
        String[] sizes = {"소형", "중형", "대형"};
        int[] capacities = {4, 6, 10, 12, 20, 30};
        for (int i = 0; i < capacities.length; i++) {
            String name = "%s 회의실 %02d".formatted(sizes[i / 2], i % 2 + 1);
            jdbc.update("""
                    INSERT INTO resources (name, type, location, status, approval_required, capacity, amenities)
                    VALUES (?, 'ROOM', ?, ?, FALSE, ?, '화이트보드')
                    """, name, "본관 " + (i / 2 + 1) + "층", i == 3 ? "MAINTENANCE" : "AVAILABLE", capacities[i]);
        }
    }

    private record Equipment(String category, int count, boolean approvalRequired) {}

    private void seedEquipment() {
        Equipment[] catalog = {
            new Equipment("일반 업무용 노트북", 5, false),
            new Equipment("고성능 노트북", 2, true),
            new Equipment("빔프로젝터", 2, false),
            new Equipment("DSLR 카메라", 2, true),
            new Equipment("카메라 렌즈", 2, true),
            new Equipment("안드로이드 테스트 단말기", 3, false),
            new Equipment("iOS 테스트 단말기", 3, true),
            new Equipment("태블릿", 3, false),
            new Equipment("회의용 마이크", 4, false),
            new Equipment("무선 마이크", 2, false),
            new Equipment("웹캠", 3, false),
            new Equipment("휴대용 모니터", 3, false),
            new Equipment("휴대용 스피커", 2, false),
            new Equipment("프레젠테이션 리모컨", 3, false),
            new Equipment("삼각대", 2, false),
            new Equipment("외장 SSD", 3, false),
            new Equipment("USB 허브", 4, false),
            new Equipment("영상 촬영용 조명", 2, false),
            new Equipment("캠코더", 2, true),
            new Equipment("휴대용 녹음기", 2, false)
        };
        int number = 0;
        for (Equipment item : catalog) {
            for (int i = 1; i <= item.count(); i++) {
                number++;
                String status = "AVAILABLE";
                if (number > 52) {
                    status = "UNAVAILABLE";
                } else if (number > 48) {
                    status = "MAINTENANCE";
                }
                jdbc.update("""
                        INSERT INTO resources
                            (name, type, location, status, approval_required, category, model_name, management_number)
                        VALUES (?, 'EQUIPMENT', '총무팀', ?, ?, ?, ?, ?)
                        """, "%s %02d".formatted(item.category(), i), status, item.approvalRequired(),
                        item.category(), item.category() + " 시연 모델", "EQ-%03d".formatted(number));
            }
        }
    }
}
