package com.ddaypen.mail;

/** 메일 발송. 구현체는 ddaypen.mail.provider로 고른다(log·disabled·brevo). */
public interface EmailSender {

    /** 보내지 못하면 SendFailed. 메시지에 키·받는 주소·본문을 넣지 않는다 */
    void send(String to, String subject, String body);

    class SendFailed extends RuntimeException {

        public SendFailed(String reason) {
            super(reason);
        }
    }
}
