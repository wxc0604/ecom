package com.ecom.ai.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.Ticket;
import com.ecom.ai.mapper.TicketMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 工单查询接口，相当于给人工客服用的后台。
 */
@RestController
@RequestMapping("/api/tickets")
@RequiredArgsConstructor
public class TicketController {

    private final TicketMapper ticketMapper;

    @GetMapping
    public List<Ticket> list(@RequestParam(value = "status", required = false) String status) {
        LambdaQueryWrapper<Ticket> q = new LambdaQueryWrapper<Ticket>()
                .orderByDesc(Ticket::getCreatedAt)
                .last("limit 20");
        if (status != null && !status.isBlank()) {
            q.eq(Ticket::getStatus, status);
        }
        return ticketMapper.selectList(q);
    }

    @PatchMapping("/{id}/close")
    public String close(@PathVariable Long id) {
        Ticket t = new Ticket();
        t.setId(id);
        t.setStatus("CLOSED");
        ticketMapper.updateById(t);
        return "工单 #" + id + " 已关闭";
    }
}
