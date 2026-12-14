package com.senior_project.services;

import com.senior_project.models.Chat;
import com.senior_project.models.Ticket;
import com.senior_project.repository.ChatRepository;
import com.senior_project.repository.TicketRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ChatService {

    private final ChatRepository chatRepository;
    private final TicketRepository ticketRepository;

    @Transactional
    public void createChatForTicket(Ticket ticket) {
        if (chatRepository.findByTicketId(ticket.getId()).isPresent()) {
            throw new IllegalStateException("Chat already exists for this ticket.");
        }

        Chat chat = new Chat();
        chat.setTicket(ticket);
        chat.setOwnerId(ticket.getCreatedBy());
        chat.setAssignedUserId(ticket.getAssignedTo());

        chatRepository.save(chat);
    }

    public Chat getChatById(UUID chatId) {
        return chatRepository.findById(chatId)
                .orElseThrow(() -> new IllegalArgumentException("Chat not found!"));
    }

    /** Owner, assignee, or an admin may access a chat. */
    public void assertCanAccess(Chat chat, UUID userId, boolean isAdmin) {
        boolean member = chat.getOwnerId().equals(userId)
                || (chat.getAssignedUserId() != null && chat.getAssignedUserId().equals(userId));
        if (!member && !isAdmin) {
            throw new SecurityException("You are not part of this chat.");
        }
    }

    public Chat getChatByTicketId(UUID ticketId) {
        return chatRepository.findByTicketId(ticketId)
                .orElseThrow(() -> new IllegalArgumentException("Chat not found for this ticket."));
    }
}
