package com.vrpano.config;

import com.vrpano.interceptor.AuthInterceptor;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.File;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {
    
    private final AuthInterceptor authInterceptor;

    @Value("${file.vrimage.base-path:./VRimage}")
    private String vrImageBasePath;

    @Value("${file.vrvideo.base-path:./VRvideo}")
    private String vrVideoBasePath;

    @PostConstruct
    public void logConfig() {
        String userDir = System.getProperty("user.dir");
        log.info("=== WebMvcConfig 资源路径配置 ===");
        log.info("当前工作目录: {}", userDir);
        log.info("VRimage 基础路径: {}", vrImageBasePath);
        log.info("VRvideo 基础路径: {}", vrVideoBasePath);

        File vrImageDir = new File(vrImageBasePath);
        log.info("VRimage 目录存在: {}, 绝对路径: {}", vrImageDir.exists(), vrImageDir.getAbsolutePath());
        if (vrImageDir.exists() && vrImageDir.isDirectory()) {
            String[] userDirs = vrImageDir.list();
            log.info("VRimage 目录下的用户目录数量: {}", userDirs != null ? userDirs.length : 0);
        }

        File vrVideoDir = new File(vrVideoBasePath);
        log.info("VRvideo 目录存在: {}, 绝对路径: {}", vrVideoDir.exists(), vrVideoDir.getAbsolutePath());
    }
    
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String vrImageAbsolutePath = new File(vrImageBasePath).getAbsolutePath().replace("\\", "/");
        String vrVideoAbsolutePath = new File(vrVideoBasePath).getAbsolutePath().replace("\\", "/");

        // 确保路径以 / 开头（Windows绝对路径需要加 / 前缀）
        if (!vrImageAbsolutePath.startsWith("/")) {
            vrImageAbsolutePath = "/" + vrImageAbsolutePath;
        }
        if (!vrVideoAbsolutePath.startsWith("/")) {
            vrVideoAbsolutePath = "/" + vrVideoAbsolutePath;
        }

        String vrImageLocation = "file:" + vrImageAbsolutePath + "/";
        String vrVideoLocation = "file:" + vrVideoAbsolutePath + "/";

        log.info("VRimage 资源映射路径: {}", vrImageLocation);
        log.info("VRvideo 资源映射路径: {}", vrVideoLocation);

        registry.addResourceHandler("/themes/**")
                .addResourceLocations("file:./src/main/resources/static/themes/", "classpath:/static/themes/");

        registry.addResourceHandler("/uploads/**")
                .addResourceLocations("file:./uploads/", "file:./src/main/resources/static/uploads/", "classpath:/static/uploads/");

        registry.addResourceHandler("/VRphoto/**")
                .addResourceLocations("file:./VRphoto/");

        registry.addResourceHandler("/VRimage/**")
                .addResourceLocations(vrImageLocation, "file:./VRimage/");

        registry.addResourceHandler("/VRvideo/**")
                .addResourceLocations(vrVideoLocation, "file:./VRvideo/");

        registry.addResourceHandler("/mu-plugins/**")
                .addResourceLocations("file:./src/main/resources/static/mu-plugins/", "classpath:/static/mu-plugins/");

        registry.addResourceHandler("/plugins/**")
                .addResourceLocations("file:./src/main/resources/static/plugins/", "classpath:/static/plugins/");

        registry.addResourceHandler("/article/**")
                .addResourceLocations("file:./src/main/resources/static/article/", "classpath:/static/article/");

        registry.addResourceHandler("/team/**")
                .addResourceLocations("file:./src/main/resources/static/team/", "classpath:/static/team/");

        registry.addResourceHandler("/showcases/**")
                .addResourceLocations("file:./src/main/resources/static/showcases/", "classpath:/static/showcases/");

        registry.addResourceHandler("/preview/**")
                .addResourceLocations("file:./src/main/resources/static/preview/", "classpath:/static/preview/");

        registry.addResourceHandler("/projects/**")
                .addResourceLocations("file:./src/main/resources/static/projects/", "classpath:/static/projects/");

        registry.addResourceHandler("/office/**")
                .addResourceLocations("file:./src/main/resources/static/office/", "classpath:/static/office/");

        registry.addResourceHandler("/news/**")
                .addResourceLocations("file:./src/main/resources/static/news/", "classpath:/static/news/");

        registry.addResourceHandler("/staff/**")
                .addResourceLocations("file:./src/main/resources/static/staff/", "classpath:/static/staff/");

        registry.addResourceHandler("/disciplines/**")
                .addResourceLocations("file:./src/main/resources/static/disciplines/", "classpath:/static/disciplines/");

        registry.addResourceHandler("/collections/**")
                .addResourceLocations("file:./src/main/resources/static/collections/", "classpath:/static/collections/");

        registry.addResourceHandler("/case-studies/**")
                .addResourceLocations("file:./src/main/resources/static/case-studies/", "classpath:/static/case-studies/");

        registry.addResourceHandler("/portfolio/**")
                .addResourceLocations("file:./src/main/resources/static/portfolio/", "classpath:/static/portfolio/");

        registry.addResourceHandler("/contact/**")
                .addResourceLocations("file:./src/main/resources/static/contact/", "classpath:/static/contact/");

        registry.addResourceHandler("/jobs/**")
                .addResourceLocations("file:./src/main/resources/static/jobs/", "classpath:/static/jobs/");

        registry.addResourceHandler("/studio/**")
                .addResourceLocations("file:./src/main/resources/static/studio/", "classpath:/static/studio/");

        registry.addResourceHandler("/static/**")
                .addResourceLocations("file:./src/main/resources/static/static/", "classpath:/static/static/");
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns(
                    "/mu-plugins/**",
                    "/plugins/**",
                    "/themes/**",
                    "/css/**",
                    "/js/**",
                    "/uploads/**",
                    "/VRimage/**",
                    "/VRvideo/**",
                    "/VRphoto/**",
                    "/favicon.ico",
                    "/robots.txt"
                );
    }
}
