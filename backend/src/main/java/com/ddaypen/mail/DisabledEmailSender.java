package com.ddaypen.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 운영(prod)에서 메일 발송을 아직 켜지 않았을 때(2026-11-19 결정: Render 무료 플랜은 SMTP 포트를 막아 보류).
 * 보내지 않고, 인증·재설정 링크(토큰)나 주소도 로그에 남기지 않는다. 가입한 사람은 관리자가 DB에서 인증 처리한다(docs/deploy.md).
 * 메일을 켤 때는 이 클래스 대신 SMTP 구현체를 prod 프로필에 둔다.
 */
@Component
@Profile("prod")
public class DisabledEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(DisabledEmailSender.class);

    @Override
    public void send(String to, String subject, String body) {
        log.warn("mail disabled: not sent (subject={})", subject);
    }
}
