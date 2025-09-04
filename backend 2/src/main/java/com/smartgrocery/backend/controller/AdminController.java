package com.smartgrocery.backend.controller;

import com.smartgrocery.backend.service.NotificationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
@CrossOrigin(origins = "*")
public class AdminController {

    @Autowired
    private NotificationService notificationService;

    @GetMapping("/notifications")
    public ResponseEntity<List<String>> getNotifications(@RequestParam("email") String email) {
        return ResponseEntity.ok(notificationService.getNotifications(email));
    }
}


