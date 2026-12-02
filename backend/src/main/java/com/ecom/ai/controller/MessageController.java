package com.ecom.ai.controller;

import com.ecom.ai.entity.Message;
import com.ecom.ai.security.RequireLogin;
import com.ecom.ai.security.UserContext;
import com.ecom.ai.service.MessageService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RequireLogin
@RestController
@RequestMapping("/api/messages")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;

    @GetMapping
    public List<Message> list() {
        return messageService.list(UserContext.require());
    }

    @GetMapping("/unread")
    public Map<String, Object> unread() {
        return Map.of("count", messageService.unreadCount(UserContext.require()));
    }

    @PostMapping("/{id}/read")
    public Map<String, Object> read(@PathVariable Long id) {
        messageService.markRead(UserContext.require(), id);
        return Map.of("success", true);
    }

    @PostMapping("/read-all")
    public Map<String, Object> readAll() {
        messageService.markAllRead(UserContext.require());
        return Map.of("success", true);
    }
}
