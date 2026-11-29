package com.edu360.api.documents;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class NotConfiguredFileScanner {
    @Bean
    @ConditionalOnMissingBean(FileScanner.class)
    FileScanner fileScanner() {
        return (storageKey, contentType, sizeBytes) -> FileScanner.Result.NOT_CONFIGURED;
    }
}
