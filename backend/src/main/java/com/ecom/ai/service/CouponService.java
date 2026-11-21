package com.ecom.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.CouponTemplate;
import com.ecom.ai.entity.UserCoupon;
import com.ecom.ai.mapper.CouponTemplateMapper;
import com.ecom.ai.mapper.UserCouponMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class CouponService {

    private final CouponTemplateMapper templateMapper;
    private final UserCouponMapper userCouponMapper;

    public record CouponView(Long userCouponId, Long templateId, String name, String type,
                             BigDecimal threshold, BigDecimal amount, BigDecimal discount,
                             String status, String orderNo) {
    }

    /** 可领取的券（领券中心） */
    public List<Map<String, Object>> available(Long userId) {
        List<CouponTemplate> templates = templateMapper.selectList(
                new LambdaQueryWrapper<CouponTemplate>()
                        .eq(CouponTemplate::getStatus, 1)
                        .orderByAsc(CouponTemplate::getThreshold));

        List<Map<String, Object>> result = new ArrayList<>();
        for (CouponTemplate t : templates) {
            long received = userCouponMapper.selectCount(new LambdaQueryWrapper<UserCoupon>()
                    .eq(UserCoupon::getUserId, userId)
                    .eq(UserCoupon::getTemplateId, t.getId()));

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("templateId", t.getId());
            m.put("name", t.getName());
            m.put("type", t.getType());
            m.put("threshold", t.getThreshold());
            m.put("amount", t.getAmount());
            m.put("discount", t.getDiscount());
            m.put("remaining", Math.max(0, t.getTotal() - t.getReceived()));
            m.put("received", received > 0);
            result.add(m);
        }
        return result;
    }

    @Transactional
    public void receive(Long userId, Long templateId) {
        CouponTemplate t = templateMapper.selectById(templateId);
        if (t == null || t.getStatus() == null || t.getStatus() != 1) {
            throw new IllegalArgumentException("优惠券不存在或已下架");
        }
        if (t.getReceived() >= t.getTotal()) {
            throw new IllegalStateException("该券已被领完");
        }
        long exists = userCouponMapper.selectCount(new LambdaQueryWrapper<UserCoupon>()
                .eq(UserCoupon::getUserId, userId)
                .eq(UserCoupon::getTemplateId, templateId));
        if (exists > 0) {
            throw new IllegalStateException("你已经领过这张券了");
        }

        UserCoupon uc = new UserCoupon();
        uc.setUserId(userId);
        uc.setTemplateId(templateId);
        uc.setStatus("UNUSED");
        uc.setReceivedAt(LocalDateTime.now());
        userCouponMapper.insert(uc);

        t.setReceived(t.getReceived() + 1);
        templateMapper.updateById(t);
        log.info("用户 {} 领取优惠券 {}", userId, t.getName());
    }

    /** 我的券 */
    public List<CouponView> myCoupons(Long userId, String status) {
        List<UserCoupon> list = userCouponMapper.selectList(new LambdaQueryWrapper<UserCoupon>()
                .eq(UserCoupon::getUserId, userId)
                .orderByDesc(UserCoupon::getId));
        List<CouponView> result = new ArrayList<>();
        for (UserCoupon uc : list) {
            CouponTemplate t = templateMapper.selectById(uc.getTemplateId());
            if (t == null) continue;
            if (status != null && !status.isBlank() && !status.equals(uc.getStatus())) continue;
            result.add(new CouponView(uc.getId(), t.getId(), t.getName(), t.getType(),
                    t.getThreshold(), t.getAmount(), t.getDiscount(), uc.getStatus(), uc.getOrderNo()));
        }
        return result;
    }

    /** 某个金额下可用的券 */
    public List<CouponView> usable(Long userId, BigDecimal amount) {
        List<CouponView> result = new ArrayList<>();
        for (CouponView v : myCoupons(userId, "UNUSED")) {
            if (v.threshold() == null || amount.compareTo(v.threshold()) >= 0) {
                result.add(v);
            }
        }
        return result;
    }

    /** 计算优惠金额（不落库） */
    public BigDecimal calculate(CouponView coupon, BigDecimal amount) {
        if (coupon.threshold() != null && amount.compareTo(coupon.threshold()) < 0) {
            throw new IllegalStateException("订单金额未达到使用门槛");
        }
        if ("AMOUNT".equals(coupon.type())) {
            return coupon.amount() == null ? BigDecimal.ZERO : coupon.amount();
        }
        if ("DISCOUNT".equals(coupon.type()) && coupon.discount() != null) {
            BigDecimal discounted = amount.multiply(coupon.discount()).setScale(2, RoundingMode.HALF_UP);
            return amount.subtract(discounted).max(BigDecimal.ZERO);
        }
        return BigDecimal.ZERO;
    }

    /** 校验并返回可用券 */
    public CouponView requireUsable(Long userId, Long userCouponId, BigDecimal amount) {
        UserCoupon uc = userCouponMapper.selectById(userCouponId);
        if (uc == null || !uc.getUserId().equals(userId)) {
            throw new IllegalArgumentException("优惠券不存在");
        }
        if (!"UNUSED".equals(uc.getStatus())) {
            throw new IllegalStateException("该优惠券已使用或已失效");
        }
        CouponTemplate t = templateMapper.selectById(uc.getTemplateId());
        if (t == null) {
            throw new IllegalArgumentException("优惠券不存在");
        }
        CouponView view = new CouponView(uc.getId(), t.getId(), t.getName(), t.getType(),
                t.getThreshold(), t.getAmount(), t.getDiscount(), uc.getStatus(), uc.getOrderNo());
        if (view.threshold() != null && amount.compareTo(view.threshold()) < 0) {
            throw new IllegalStateException("订单金额未达到「" + view.name() + "」的使用门槛");
        }
        return view;
    }

    /** 下单成功后标记已使用 */
    @Transactional
    public void markUsed(Long userCouponId, String orderNo) {
        UserCoupon uc = userCouponMapper.selectById(userCouponId);
        if (uc == null) return;
        uc.setStatus("USED");
        uc.setOrderNo(orderNo);
        uc.setUsedAt(LocalDateTime.now());
        userCouponMapper.updateById(uc);
    }

    /** 商家创建店铺券 */
    @Transactional
    public CouponTemplate createForShop(Long shopId, String name, String type,
                                        BigDecimal threshold, BigDecimal amount,
                                        BigDecimal discount, Integer total) {
        CouponTemplate t = new CouponTemplate();
        t.setShopId(shopId);
        t.setName(name);
        t.setType(type);
        t.setThreshold(threshold == null ? BigDecimal.ZERO : threshold);
        t.setAmount(amount);
        t.setDiscount(discount);
        t.setTotal(total == null ? 100 : total);
        t.setReceived(0);
        t.setStatus(1);
        t.setStartAt(LocalDateTime.now());
        t.setEndAt(LocalDateTime.now().plusYears(1));
        templateMapper.insert(t);
        return t;
    }

    public List<CouponTemplate> shopCoupons(Long shopId) {
        return templateMapper.selectList(new LambdaQueryWrapper<CouponTemplate>()
                .eq(CouponTemplate::getShopId, shopId)
                .orderByDesc(CouponTemplate::getId));
    }
}
