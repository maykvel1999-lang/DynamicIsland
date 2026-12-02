package com.maykvel.dynamicisland.services

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NotificationMonitorService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        // Позже здесь будем ловить музыку и звонки
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        // 
    }
}
