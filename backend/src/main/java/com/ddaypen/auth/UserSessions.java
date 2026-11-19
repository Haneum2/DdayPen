package com.ddaypen.auth;

import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Component;

/** 한 사용자의 모든 기기 로그인(DB 세션)을 끊는다. 비밀번호 재설정·계정 삭제 때 쓴다 */
@Component
public class UserSessions {

    private final FindByIndexNameSessionRepository<? extends Session> sessions;

    public UserSessions(FindByIndexNameSessionRepository<? extends Session> sessions) {
        this.sessions = sessions;
    }

    /** loginId: 세션의 사용자 이름(AuthUser.getName()) */
    public void logoutAll(String loginId) {
        sessions.findByPrincipalName(loginId).keySet().forEach(sessions::deleteById);
    }
}
