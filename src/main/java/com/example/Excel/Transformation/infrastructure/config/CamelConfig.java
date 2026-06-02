package com.example.Excel.Transformation.infrastructure.config;



import org.apache.camel.CamelContext;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.spring.boot.CamelContextConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Camel infrastructure configuration.
 * Registers beans and applies context-level settings.
 */
@Configuration
public class CamelConfig {

    /**
     * ProducerTemplate used by the controller to fire the Camel route.
     * Declared here so it's Spring-managed and can be injected.
     */
    @Bean
    public ProducerTemplate producerTemplate(CamelContext camelContext) throws Exception {
        ProducerTemplate template = camelContext.createProducerTemplate();
        template.start();
        return template;
    }

    /**
     * Apply global Camel context settings at startup.
     */
    @Bean
    public CamelContextConfiguration camelContextConfiguration() {
        return new CamelContextConfiguration() {
            @Override
            public void beforeApplicationStart(CamelContext context) {
//                context.setName("ExcelTransformCamelContext");
                // Fail fast on route startup errors
                context.setAutoStartup(true);
            }

            @Override
            public void afterApplicationStart(CamelContext camelContext) {
                // no-op
            }
        };
    }
}
