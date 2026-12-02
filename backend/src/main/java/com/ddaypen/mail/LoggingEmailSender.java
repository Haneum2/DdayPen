package com.ddaypen.mail;

import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 개발용(provider=log, 로컬 기본): 실제로 보내지 않고 로그에 출력한다.
 * 링크가 로그에 남아 로그를 볼 수 있는 사람이 남의 계정을 인증할 수 있으므로 prod에서는 시작을 막는다.
 */
@Component
@ConditionalOnProperty(name = "ddaypen.mail.provider", havingValue = "log", matchIfMissing = true)
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    public LoggingEmailSender(Environment env) {
        if (Arrays.asList(env.getActiveProfiles()).contains("prod")) {
            throw new IllegalStateException("prod에서는 DDAYPEN_MAIL_PROVIDER=log를 쓸 수 없어요(인증 링크가 로그에 남음). brevo나 disabled를 쓰세요.");
        }
    }

    @Override
    public void send(String to, String subject, String body) {
        log.info("\n[개발용 메일] to={}\n제목: {}\n{}", to, subject, body);
    }
}
