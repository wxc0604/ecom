package com.ecom.ai.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ecom.ai.entity.Order;
import com.ecom.ai.entity.KbDocument;
import com.ecom.ai.entity.OrderItem;
import com.ecom.ai.entity.Product;
import com.ecom.ai.entity.Sku;
import com.ecom.ai.entity.Ticket;
import com.ecom.ai.mapper.KbDocumentMapper;
import com.ecom.ai.mapper.OrderItemMapper;
import com.ecom.ai.mapper.OrderMapper;
import com.ecom.ai.mapper.ProductMapper;
import com.ecom.ai.mapper.SkuMapper;
import com.ecom.ai.mapper.TicketMapper;
import dev.langchain4j.agent.tool.ToolMemoryId;
import com.ecom.ai.security.AgentSessionRegistry;
import com.ecom.ai.service.OrderService;
import com.ecom.ai.service.ProductContextService;
import com.ecom.ai.service.VectorStoreService;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 暴露给大模型的工具集。
 *
 * 关键认知：
 *   这些方法不是"我调用的"，是"模型自己决定调用的"。
 *   模型看到方法的 @Tool 描述，自己判断要不要调、传什么参数。
 *   所以描述写得越清楚，模型决策越准。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ShopTools {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Map<String, String> STATUS_TEXT = Map.of(
            "PENDING", "待支付",
            "PAID", "已付款待发货",
            "SHIPPED", "已发货在途",
            "DELIVERED", "已签收",
            "REFUNDING", "退款处理中",
            "CLOSED", "已关闭"
    );

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final ProductMapper productMapper;
    private final SkuMapper skuMapper;
    private final TicketMapper ticketMapper;
    private final KbDocumentMapper kbDocumentMapper;
    private final VectorStoreService vectorStore;
    private final OrderService orderService;
    private final ProductContextService productContext;
    private final AgentSessionRegistry sessionRegistry;

    @Tool("根据订单号查询订单的详细状态、下单时间、金额和商品明细。用户提供了订单号，或问某个具体订单的情况时调用。")
    public String queryOrder(@ToolMemoryId String sessionId,
                             @P("订单号，例如 SO20251113001") String orderNo) {
        log.info("🔧 [工具调用] queryOrder(orderNo={})", orderNo);

        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo.trim()));
        if (order == null) {
            return "没有找到订单号为 " + orderNo + " 的订单，请确认订单号是否正确。";
        }
        // 越权保护：必须登录，且只能查自己的订单
        Long uid = sessionRegistry.userIdOf(sessionId);
        if (uid == null) {
            return "用户当前还没有登录，请先引导他登录后再查询订单。";
        }
        if (!order.getUserId().equals(uid)) {
            return "没有找到订单号为 " + orderNo + " 的订单，请确认订单号是否正确。";
        }

        List<OrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, order.getId()));

        String itemText = items.isEmpty() ? "（无商品明细）" : items.stream()
                .map(i -> i.getProductName() + " " + i.getSpec() + " ×" + i.getQty())
                .collect(Collectors.joining("；"));

        return String.format("订单号：%s；状态：%s；下单时间：%s；订单金额：%s 元；商品：%s",
                order.getOrderNo(),
                STATUS_TEXT.getOrDefault(order.getStatus(), order.getStatus()),
                order.getCreatedAt().format(DATE),
                order.getTotalAmount(),
                itemText);
    }

    @Tool("查询当前登录用户最近的订单列表。用户没说订单号、只想看'我的订单'或'最近买了什么'时调用。不需要任何参数。")
    public String listUserOrders(@ToolMemoryId String sessionId) {
        Long userId = sessionRegistry.userIdOf(sessionId);
        if (userId == null) {
            return "用户当前还没有登录，请先引导他登录后再查看订单。";
        }
        log.info("🔧 [工具调用] listUserOrders(userId={})", userId);

        List<Order> orders = orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .eq(Order::getUserId, userId)
                .orderByDesc(Order::getCreatedAt)
                .last("limit 5"));

        if (orders.isEmpty()) {
            return "用户 " + userId + " 名下没有查到订单。";
        }

        return orders.stream()
                .map(o -> String.format("%s（%s，%s 元，%s）",
                        o.getOrderNo(),
                        STATUS_TEXT.getOrDefault(o.getStatus(), o.getStatus()),
                        o.getTotalAmount(),
                        o.getCreatedAt().format(DATE)))
                .collect(Collectors.joining("\n"));
    }

    @Tool("按商品名称查询库存和可选规格。用户问'有没有货''都有什么颜色/尺码'时调用。")
    public String checkStock(@P("商品名称或关键词，例如 耳机、跑鞋") String productName) {
        log.info("🔧 [工具调用] checkStock(productName={})", productName);

        List<Product> products = productMapper.selectList(new LambdaQueryWrapper<Product>()
                .like(Product::getName, productName)
                .eq(Product::getStatus, 1)
                .last("limit 5"));

        if (products.isEmpty()) {
            return "没有找到名称包含「" + productName + "」的商品。";
        }

        StringBuilder sb = new StringBuilder();
        for (Product p : products) {
            List<Sku> skus = skuMapper.selectList(
                    new LambdaQueryWrapper<Sku>().eq(Sku::getProductId, p.getId()));

            sb.append("商品：").append(p.getName())
              .append("（售价 ").append(p.getPrice()).append(" 元）\n  规格库存：");

            if (skus.isEmpty()) {
                sb.append("无规格信息");
            } else {
                sb.append(skus.stream()
                        .map(s -> String.format("%s（skuId=%d）%s",
                                s.getSpec(), s.getId(),
                                s.getStock() > 0 ? "有货 " + s.getStock() + " 件" : "缺货"))
                        .collect(Collectors.joining("，")));
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    @Tool("按关键词搜索商品，返回名称、价格和卖点。用户想买某类商品、询问价格或推荐时调用。")
    public String searchProducts(@ToolMemoryId String sessionId,
                                 @P("商品关键词，例如 降噪耳机、保温杯") String keyword) {
        log.info("🔧 [工具调用] searchProducts(keyword={})", keyword);

        List<Product> products = queryByTerms(splitTerms(keyword));

        // 第一轮没结果 → 退一步按单字模糊匹配（"跑鞋" → 跑 + 鞋，能命中"轻量跑步鞋"）
        if (products.isEmpty()) {
            products = queryByTerms(singleChars(keyword));
        }

        if (products.isEmpty()) {
            return "没有搜索到与「" + keyword + "」相关的商品。可以建议用户换个更宽泛的关键词。";
        }

        // 顺手缓存成结构化卡片，SSE 层会推给前端渲染
        productContext.remember(sessionId, products.stream()
                .map(p -> new ProductContextService.ProductCard(
                        p.getId(), p.getShopId(), p.getName(), p.getCategory(), p.getPrice(),
                        p.getCoverUrl(), p.getSellingPoints(), totalStock(p.getId())))
                .toList());

        // 商品表里只有简介，详细参数在知识库文档里（35dB、重量、回弹率这些）。
        // 所以这里要顺带把该商品的完整说明拼上，否则模型答不了参数类问题。
        return products.stream()
                .map(p -> {
                    String detail = findProductDoc(p.getName());
                    return String.format("%s｜%s 元｜卖点：%s｜简介：%s%s",
                            p.getName(), p.getPrice(), p.getSellingPoints(),
                            p.getDescription() == null ? "无" : p.getDescription(),
                            detail.isEmpty() ? "" : "\n详细说明：" + detail);
                })
                .collect(Collectors.joining("\n\n---\n\n"));
    }

    /** 商品所有规格的库存总和 */
    private int totalStock(Long productId) {
        return skuMapper.selectList(new LambdaQueryWrapper<Sku>()
                        .eq(Sku::getProductId, productId))
                .stream()
                .mapToInt(s -> s.getStock() == null ? 0 : s.getStock())
                .sum();
    }

    /** 去知识库里找该商品的详细说明文档（type=PRODUCT） */
    private String findProductDoc(String productName) {
        List<KbDocument> docs = kbDocumentMapper.selectList(new LambdaQueryWrapper<KbDocument>()
                .eq(KbDocument::getType, "PRODUCT")
                .like(KbDocument::getTitle, productName)
                .last("limit 1"));
        return docs.isEmpty() ? "" : docs.get(0).getContent();
    }

    /** 按一组关键词逐个查库并去重合并 */
    private List<Product> queryByTerms(List<String> terms) {
        List<Product> products = new java.util.ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();

        for (String term : terms) {
            if (term.isBlank()) {
                continue;
            }
            List<Product> found = productMapper.selectList(new LambdaQueryWrapper<Product>()
                    .and(w -> w.like(Product::getName, term)
                              .or().like(Product::getSellingPoints, term)
                              .or().like(Product::getDescription, term)
                              .or().like(Product::getCategory, term)
                              .or().like(Product::getBrand, term))
                    .eq(Product::getStatus, 1)
                    .last("limit 5"));
            for (Product p : found) {
                if (seen.add(p.getId())) {
                    products.add(p);
                }
            }
            if (products.size() >= 5) {
                break;
            }
        }
        return products;
    }

    /**
     * 中文关键词拆分：完整词 + 所有 2 字滑窗。
     * 例："降噪耳机" → [降噪耳机, 降噪, 噪耳, 耳机]
     */
    private List<String> splitTerms(String keyword) {
        String k = keyword == null ? "" : keyword.trim();
        if (k.length() <= 2) {
            return List.of(k);
        }
        java.util.LinkedHashSet<String> terms = new java.util.LinkedHashSet<>();
        terms.add(k);
        for (int i = 0; i < k.length() - 1; i++) {
            terms.add(k.substring(i, i + 2));
        }
        return List.copyOf(terms);
    }

    /** 拆成单字，作为最后一轮兜底匹配 */
    private List<String> singleChars(String keyword) {
        String k = keyword == null ? "" : keyword.trim();
        java.util.LinkedHashSet<String> chars = new java.util.LinkedHashSet<>();
        for (char c : k.toCharArray()) {
            chars.add(String.valueOf(c));
        }
        return List.copyOf(chars);
    }

    @Tool("检索店铺知识库，包括退换货政策、退款时效、物流配送、发票、会员优惠、商品详情说明等。用户询问规则类、政策类问题时必须调用。")
    public String searchKnowledge(@P("用户的完整问题") String question) {
        log.info("🔧 [工具调用] searchKnowledge(question={})", question);

        List<VectorStoreService.ChunkHit> hits = vectorStore.search(question, 3).stream()
                .filter(h -> h.score() >= 0.45)
                .toList();

        if (hits.isEmpty()) {
            return "知识库中没有找到相关内容。";
        }

        return hits.stream()
                .map(h -> "【" + h.docTitle() + "】" + h.content())
                .collect(Collectors.joining("\n\n"));
    }

    @Tool("用户明确表示要购买某个具体规格的商品时，生成待确认订单。必须先通过 checkStock 拿到 skuId，quantity 默认 1。生成后请把订单号告诉用户，并提醒他在页面上点击「确认下单」完成购买。")
    public String prepareOrder(@ToolMemoryId String sessionId,
                               @P("商品规格ID，来自 checkStock 返回的 skuId") Long skuId,
                               @P("购买数量，默认 1") Integer quantity) {
        int qty = (quantity == null || quantity <= 0) ? 1 : quantity;
        log.info("🔧 [工具调用] prepareOrder(skuId={}, qty={})", skuId, qty);

        Long uid = sessionRegistry.userIdOf(sessionId);
        if (uid == null) {
            return "用户当前还没有登录，无法下单。请先引导他登录。";
        }

        try {
            OrderService.OrderDraft d = orderService.prepare(uid, sessionId, skuId, qty);
            return String.format(
                    "已生成待确认订单 %s：%s %s ×%d，合计 %s 元。"
                            + "请告诉用户订单号，并提醒他点击页面上的「确认下单」按钮完成购买；"
                            + "未确认前不会扣库存。",
                    d.orderNo(), d.productName(), d.spec(), d.qty(), d.totalAmount());
        } catch (IllegalArgumentException | IllegalStateException e) {
            return "无法生成订单：" + e.getMessage();
        }
    }

    @Tool("查询订单的物流轨迹。用户问'到哪了''什么时候能到''物流信息'且提供了订单号时调用。")
    public String queryLogistics(@P("订单号，例如 SO20251118003") String orderNo) {
        log.info("🔧 [工具调用] queryLogistics(orderNo={})", orderNo);
        try {
            return orderService.queryLogistics(orderNo.trim());
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    @Tool("取消已付款但还没发货的订单，会回滚库存并退款。用户明确说'取消订单''不要了'时调用。已发货的订单不能直接取消，应引导用户签收后申请退货。")
    public String cancelOrder(@P("订单号") String orderNo) {
        log.info("🔧 [工具调用] cancelOrder(orderNo={})", orderNo);
        try {
            return orderService.cancelPaidOrder(orderNo.trim());
        } catch (IllegalArgumentException | IllegalStateException e) {
            return "取消失败：" + e.getMessage();
        }
    }

    @Tool("为订单提交退款/退货申请。用户说'我要退款''申请退货''商品有问题要退'时调用。需要订单号和退款原因。")
    public String applyRefund(@P("订单号") String orderNo,
                              @P("退款原因，例如 商品有质量问题、不想要了、发错货") String reason) {
        log.info("🔧 [工具调用] applyRefund(orderNo={}, reason={})", orderNo, reason);
        try {
            return orderService.applyRefund(orderNo.trim(), reason);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return "申请退款失败：" + e.getMessage();
        }
    }

    @Tool("当无法回答用户的问题、用户明确要求找人工、或用户情绪激动要投诉时，创建人工客服工单。调用后请把工单号告诉用户。")
    public String createTicket(@ToolMemoryId String sessionId,
                               @P("问题摘要，一句话概括用户诉求，例如：用户对收到的耳机质量不满要求退款") String summary) {
        log.info("🔧 [工具调用] createTicket(sessionId={}, summary={})", sessionId, summary);

        Ticket ticket = new Ticket();
        ticket.setSessionId(sessionId);
        ticket.setUserId(sessionRegistry.userIdOf(sessionId));
        ticket.setSummary(summary);
        ticket.setStatus("OPEN");
        ticketMapper.insert(ticket);

        return String.format("已创建人工工单，工单号 #%d，问题摘要：%s。人工客服会在 30 分钟内联系用户。",
                ticket.getId(), summary);
    }
}
