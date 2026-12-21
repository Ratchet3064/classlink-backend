package me.asell.classlink.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on @Scheduled methods (see FeeScheduler). */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
