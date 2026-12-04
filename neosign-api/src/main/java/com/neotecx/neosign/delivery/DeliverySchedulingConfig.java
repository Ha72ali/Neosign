package com.neotecx.neosign.delivery;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Enables @Scheduled workers independently of which delivery channels are switched on. */
@Configuration
@EnableScheduling
public class DeliverySchedulingConfig {
}
