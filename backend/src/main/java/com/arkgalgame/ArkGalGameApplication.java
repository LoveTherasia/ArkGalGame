package com.arkgalgame;

import com.arkgalgame.config.SecurityProperties;
import com.arkgalgame.config.WebGalProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.annotation.EnableCaching;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@EnableCaching
@EnableConfigurationProperties({WebGalProperties.class, SecurityProperties.class})
public class ArkGalGameApplication {

    public static void main(String[] args) {
        SpringApplication.run(ArkGalGameApplication.class, args);
    }
}
