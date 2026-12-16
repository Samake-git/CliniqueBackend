package Gestion.Clinique.Samake.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    @org.springframework.beans.factory.annotation.Autowired
    private ModuleInterceptor modules;

    @Override
    public void addInterceptors(org.springframework.web.servlet.config.annotation.InterceptorRegistry registry) {
        var persistence = new org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor();
        persistence.setEntityManagerFactory(entityManagerFactory);
        // Ces routes choisissent la structure du compte en cours de requête : pas de session ouverte avant.
        registry.addWebRequestInterceptor(persistence).excludePathPatterns("/api/auth/login", "/api/auth/mot-de-passe-oublie",
            "/api/auth/reinitialiser-mot-de-passe");
        registry.addInterceptor(modules);
    }
    @org.springframework.beans.factory.annotation.Autowired
    private jakarta.persistence.EntityManagerFactory entityManagerFactory;
    private final String[] origins;

    public WebConfig(@Value("${KENEYASO_CORS_ORIGINS:http://localhost:4200,http://localhost:4300}") String origins) {
        this.origins = Arrays.stream(origins.split(",")).map(String::trim).filter(origin -> !origin.isEmpty()).toArray(String[]::new);
    }


    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOrigins(origins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("Authorization", "Content-Type");
    }
}
