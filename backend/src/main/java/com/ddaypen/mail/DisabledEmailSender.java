package com.ddaypen.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * provider=disabled(prod 기본): 메일 발송을 켜지 않았을 때. Render 무료 플랜은 SMTP 포트가 막혀 있어 발송은 Brevo HTTPS API(brevo)로 한다.
 * 보내지 않고, 인증·재설정 링크(토큰)나 주소도 로그에 남기지 않는다. 가입한 사람은 관리자가 DB에서 인증 처리한다(docs/deploy.md).
 */
@Component
@ConditionalOnProperty(name = "ddaypen.mail.provider", havingValue = "disabled")
public class DisabledEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(DisabledEmailSender.class);

    @Override
    public void send(String to, String subject, String body) {
        log.warn("mail disabled: not sent (subject={})", subject);
    }
}
