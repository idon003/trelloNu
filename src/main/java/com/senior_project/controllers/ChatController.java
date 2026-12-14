package com.senior_project.controllers;

import com.senior_project.models.Chat;
import com.senior_project.models.Message;
import com.senior_project.services.ChatService;
import com.senior_project.services.MessageService;
import com.senior_project.services.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/chats")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;
    private final MessageService messageService;
    private final UserService userService;

    private UUID currentUserId(Authentication auth) {
        UUID id = userService.getUserIdByEmail(auth.getName());
        if (id == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }
        return id;
    }

    private boolean isAdmin(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ADMIN"));
    }

    @GetMapping("/{ticketId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Chat> getChatByTicketId(@PathVariable UUID ticketId, Authentication auth) {
        Chat chat = chatService.getChatByTicketId(ticketId);
        chatService.assertCanAccess(chat, currentUserId(auth), isAdmin(auth));
        return ResponseEntity.ok(chat);
    }

    @PostMapping("/{chatId}/messages")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Message> sendMessage(@PathVariable UUID chatId,
                                               @RequestBody String content,
                                               Authentication auth) {
        // The sender is always the authenticated user, never a client-supplied id.
        return ResponseEntity.ok(messageService.sendMessage(chatId, currentUserId(auth), content));
    }

    @GetMapping("/{chatId}/messages")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<Message>> getMessages(@PathVariable UUID chatId, Authentication auth) {
        Chat chat = chatService.getChatById(chatId);
        chatService.assertCanAccess(chat, currentUserId(auth), isAdmin(auth));
        return ResponseEntity.ok(messageService.getMessagesByChatId(chatId));
    }
}
