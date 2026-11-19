package com.ddaypen.web;

import java.io.IOException;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * 한 서버로 서비스(배포): jar 안 static/의 프론트 파일을 주고, 없는 경로(/planner 같은 화면 주소)는 index.html을 줘서
 * 새로고침해도 화면이 열리게 한다. /api/ 아래는 여기서 다루지 않는다(없으면 404).
 * 개발 중에는 static/이 비어 있고 Vite(5173)가 프론트를 맡는다.
 */
@Configuration
public class SpaConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/static/")
                .resourceChain(true)
                .addResolver(new PathResourceResolver() {
                    @Override
                    protected Resource getResource(String path, Resource location) throws IOException {
                        Resource file = location.createRelative(path);
                        // 빈 경로("/")나 "/"로 끝나는 경로는 폴더 자체가 잡히므로 파일로 보지 않는다
                        if (!path.isEmpty() && !path.endsWith("/") && file.exists() && file.isReadable()) {
                            return file;
                        }
                        if (path.startsWith("api/")) {
                            return null;
                        }
                        Resource index = new ClassPathResource("static/index.html");
                        return index.exists() ? index : null;
                    }
                });
    }
}
