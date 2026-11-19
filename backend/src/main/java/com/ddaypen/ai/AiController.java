package com.ddaypen.ai;

import com.ddaypen.ai.AiKeyService.Status;
import com.ddaypen.auth.AuthController.AuthUser;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** AI 연동 상태와 본인 키 등록·삭제. 응답에는 키 끝 4자리만 담는다 */
@RestController
@RequestMapping("/api/ai")
public class AiController {

    /** apiKey는 요청 본문으로만 받는다(URL·로그에 남지 않게). provider: ANTHROPIC·GEMINI·OPENAI, 비우면 ANTHROPIC */
    record KeyRequest(AiProvider.Type provider, String apiKey) {

        @Override
        public String toString() {
            return "KeyRequest[provider=" + provider + ", apiKey=***]";
        }
    }

    private final AiKeyService service;

    public AiController(AiKeyService service) {
        this.service = service;
    }

    @GetMapping("/status")
    public Status status(@AuthenticationPrincipal AuthUser me) {
        return service.status(me.id());
    }

    @PutMapping("/key")
    public Status register(@AuthenticationPrincipal AuthUser me, @RequestBody KeyRequest req) {
        return service.register(me.id(), req.provider(), req.apiKey());
    }

    @DeleteMapping("/key")
    public Status delete(@AuthenticationPrincipal AuthUser me) {
        return service.delete(me.id());
    }

    /** 한도·예산 계산의 "오늘"·"이번 달" 기준 시계(테스트에서 바꿔 끼운다) */
    @Configuration
    static class ClockConfig {

        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }
    }
}
