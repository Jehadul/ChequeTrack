package com.chequetrack.notification.service;

import com.chequetrack.common.settings.SettingKeys;
import com.chequetrack.common.settings.SystemSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.support.CronTrigger;

import java.time.ZoneId;

@Configuration
@EnableScheduling
public class ReminderScheduler implements SchedulingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(ReminderScheduler.class);
    private static final String FALLBACK = "0 30 7 * * *";

    private final ReminderService reminderService;
    private final SystemSettings settings;
    private final ZoneId zone;

    public ReminderScheduler(ReminderService reminderService, SystemSettings settings,
                             @Value("${app.business-time-zone}") String zone) {
        this.reminderService = reminderService;
        this.settings = settings;
        this.zone = ZoneId.of(zone);
    }

    /** The reminder time is read again for every next run, so a change in System settings applies from the next day. */
    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addTriggerTask(reminderService::runScheduled, ctx -> {
            String cron = settings.text(SettingKeys.REMINDER_TIME);
            try {
                return new CronTrigger(cron, zone).nextExecution(ctx);
            } catch (IllegalArgumentException ex) {
                log.warn("Invalid reminder schedule '{}', using {}", cron, FALLBACK);
                return new CronTrigger(FALLBACK, zone).nextExecution(ctx);
            }
        });
    }
}
