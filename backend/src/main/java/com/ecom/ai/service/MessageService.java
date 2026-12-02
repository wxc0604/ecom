package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ecom.ai.entity.Message;
import com.ecom.ai.mapper.MessageMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class MessageService {

    private final MessageMapper messageMapper;

    /** 发送站内信（失败不影响主流程） */
    public void send(Long userId, String type, String title, String content, String link) {
        if (userId == null) {
            return;
        }
        try {
            Message m = new Message();
            m.setUserId(userId);
            m.setType(type);
            m.setTitle(title);
            m.setContent(content);
            m.setLink(link);
            m.setReadFlag(0);
            m.setCreatedAt(LocalDateTime.now());
            messageMapper.insert(m);
        } catch (Exception e) {
            log.warn("发送站内信失败 userId={}: {}", userId, e.getMessage());
        }
    }

    public List<Message> list(Long userId) {
        return messageMapper.selectList(new LambdaQueryWrapper<Message>()
                .eq(Message::getUserId, userId)
                .orderByDesc(Message::getId)
                .last("limit 50"));
    }

    public long unreadCount(Long userId) {
        return messageMapper.selectCount(new LambdaQueryWrapper<Message>()
                .eq(Message::getUserId, userId)
                .eq(Message::getReadFlag, 0));
    }

    @Transactional
    public void markRead(Long userId, Long id) {
        messageMapper.update(null, new UpdateWrapper<Message>()
                .set("read_flag", 1)
                .eq("id", id)
                .eq("user_id", userId));
    }

    @Transactional
    public void markAllRead(Long userId) {
        messageMapper.update(null, new UpdateWrapper<Message>()
                .set("read_flag", 1)
                .eq("user_id", userId)
                .eq("read_flag", 0));
    }
}
