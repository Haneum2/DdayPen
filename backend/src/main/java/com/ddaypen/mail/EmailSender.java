package com.ddaypen.mail;

/** 메일 발송. 운영 환경에서는 SMTP나 발송 서비스 구현체를 추가한다(prod 프로필). */
public interface EmailSender {

    void send(String to, String subject, String body);
}
