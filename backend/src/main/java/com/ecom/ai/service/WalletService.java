package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.User;
import com.ecom.ai.entity.WalletRecord;
import com.ecom.ai.mapper.UserMapper;
import com.ecom.ai.mapper.WalletRecordMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class WalletService {

    private final UserMapper userMapper;
    private final WalletRecordMapper recordMapper;

    public Map<String, Object> summary(Long userId) {
        User user = userMapper.selectById(userId);
        List<WalletRecord> records = recordMapper.selectList(new LambdaQueryWrapper<WalletRecord>()
                .eq(WalletRecord::getUserId, userId)
                .orderByDesc(WalletRecord::getId)
                .last("limit 50"));

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("balance", user == null || user.getBalance() == null
                ? BigDecimal.ZERO : user.getBalance());
        m.put("points", user == null || user.getPoints() == null ? 0 : user.getPoints());
        m.put("records", records);
        return m;
    }

    /** 充值（演示环境直接到账） */
    @Transactional
    public BigDecimal recharge(Long userId, BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("充值金额必须大于 0");
        }
        if (amount.compareTo(new BigDecimal("10000")) > 0) {
            throw new IllegalArgumentException("单次充值不能超过 10000 元");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new IllegalArgumentException("用户不存在");
        }
        BigDecimal before = user.getBalance() == null ? BigDecimal.ZERO : user.getBalance();
        BigDecimal after = before.add(amount);
        user.setBalance(after);
        userMapper.updateById(user);

        writeRecord(userId, "RECHARGE", amount, after, "余额充值");
        log.info("用户 {} 充值 {} 元，余额 {}", userId, amount, after);
        return after;
    }

    /** 扣款（余额支付） */
    @Transactional
    public void deduct(Long userId, BigDecimal amount, String remark) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new IllegalArgumentException("用户不存在");
        }
        BigDecimal before = user.getBalance() == null ? BigDecimal.ZERO : user.getBalance();
        if (before.compareTo(amount) < 0) {
            throw new IllegalStateException("余额不足，当前余额 ¥" + before + "，请先充值");
        }
        BigDecimal after = before.subtract(amount);
        user.setBalance(after);
        userMapper.updateById(user);

        writeRecord(userId, "PAY", amount.negate(), after, remark);
        log.info("用户 {} 余额支付 {} 元，剩余 {}", userId, amount, after);
    }

    private void writeRecord(Long userId, String type, BigDecimal amount,
                             BigDecimal after, String remark) {
        WalletRecord r = new WalletRecord();
        r.setUserId(userId);
        r.setType(type);
        r.setAmount(amount);
        r.setBalanceAfter(after);
        r.setRemark(remark);
        r.setCreatedAt(LocalDateTime.now());
        recordMapper.insert(r);
    }
}
