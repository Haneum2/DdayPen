package com.ddaypen.mail;

import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * ddaypen.mail.*: 발송 방식과 남용 방지 수치. 키·발신 주소는 환경 변수로만(DDAYPEN_BREVO_API_KEY, DDAYPEN_MAIL_FROM).
 * provider: log(개발, 로그에 출력) · disabled(보내지 않음, prod 기본) · brevo(Brevo HTTPS API)
 */
@ConfigurationProperties("ddaypen.mail")
public record MailProperties(
        @DefaultValue("log") String provider,
        @DefaultValue("") String from,
        @DefaultValue("디데이펜") String fromName,
        @DefaultValue("") String brevoApiKey,
        @DefaultValue("https://api.brevo.com/v3/smtp/email") String brevoUrl,
        @DefaultValue("10") int timeoutSeconds,
        /** 같은 이메일로 1시간에 받을 수 있는 메일 요청(가입·인증 재발송·재설정 요청 합) */
        @DefaultValue("5") int perEmailPerHour,
        /** 같은 IP에서 1시간에 보낼 수 있는 메일 요청 */
        @DefaultValue("20") int perIpPerHour,
        /** 서비스 전체가 최근 24시간에 보내는 메일 상한(Brevo 무료 하루 300통 보호) */
        @DefaultValue("250") int dailyLimit) {

    public MailProperties {
        if (!Set.of("log", "disabled", "brevo").contains(provider)) {
            throw new IllegalArgumentException("ddaypen.mail.provider는 log·disabled·brevo 중 하나여야 해요.");
        }
        if ("brevo".equals(provider) && (brevoApiKey.isBlank() || from.isBlank())) {
            throw new IllegalArgumentException("brevo 발송에는 DDAYPEN_BREVO_API_KEY와 DDAYPEN_MAIL_FROM이 필요해요.");
        }
    }

    @Override
    public String toString() {
        return "MailProperties[provider=" + provider + ", brevoApiKey=***]";
    }
}
