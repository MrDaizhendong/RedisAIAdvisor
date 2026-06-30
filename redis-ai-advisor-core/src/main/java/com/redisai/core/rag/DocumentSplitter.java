package com.redisai.core.rag;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 通用文本切分器。
 * <p>
 * 将长文本按固定大小切分为多个块（chunk），支持重叠窗口（overlap），
 * 确保相邻块之间保留上下文信息，为后续的文本向量化提供合适大小的片段。
 * 切分时优先在自然断点（句号、换行符等）处截断，避免截断单词或句子。
 * </p>
 *
 * <h3>使用示例</h3>
 * <pre>{@code
 * @Autowired
 * private DocumentSplitter documentSplitter;
 *
 * List<String> chunks = documentSplitter.split(longText, 800, 100);
 * }</pre>
 *
 * <h3>切分策略</h3>
 * <ul>
 *   <li>文本长度 &le; chunkSize 时，直接返回单元素列表</li>
 *   <li>否则使用滑动窗口：起始位置 0，步长为 chunkSize - overlap</li>
 *   <li>每个窗口尝试在自然断点处截断，找不到时退化为字符截断</li>
 *   <li>最后一个块不足 chunkSize 时保留原样</li>
 * </ul>
 *
 * @since 1.0.0
 */
@Slf4j
@Component
public class DocumentSplitter {

    /**
     * 将纯文本按固定大小切分为多个块，支持重叠。
     *
     * @param text      待切分的纯文本
     * @param chunkSize 每个块的目标字符数（如 800）
     * @param overlap   相邻块之间的重叠字符数（如 100）
     * @return 切分后的文本块列表，不会为 null
     * @throws IllegalArgumentException 如果 chunkSize &le; 0 或 overlap &lt; 0 或 overlap &ge; chunkSize
     */
    public List<String> split(String text, int chunkSize, int overlap) {
        if (text == null || text.isEmpty()) {
            return List.of();
        }
        if (chunkSize <= 0) {
            throw new IllegalArgumentException("chunkSize 必须大于 0，当前值: " + chunkSize);
        }
        if (overlap < 0) {
            throw new IllegalArgumentException("overlap 不能为负数，当前值: " + overlap);
        }
        if (overlap >= chunkSize) {
            throw new IllegalArgumentException(
                    "overlap (" + overlap + ") 必须小于 chunkSize (" + chunkSize + ")");
        }

        // 文本长度不超过 chunkSize，直接返回
        if (text.length() <= chunkSize) {
            return List.of(text);
        }

        List<String> chunks = new ArrayList<>();
        int step = chunkSize - overlap;
        int start = 0;

        while (start < text.length()) {
            int idealEnd = Math.min(start + chunkSize, text.length());

            // 如果已到文本末尾，取剩余部分
            if (idealEnd == text.length()) {
                String chunk = text.substring(start);
                chunks.add(chunk);
                break;
            }

            // 在自然断点处截断
            int breakPoint = findBreakPoint(text, idealEnd, start, overlap);
            String chunk = text.substring(start, breakPoint);
            chunks.add(chunk);

            // 下一窗口起始位置
            start = breakPoint - overlap;
            if (start >= text.length()) {
                break;
            }
        }

        log.debug("文本切分完成: 总长度 {} 字符, chunkSize={}, overlap={}, 生成 {} 个块",
                text.length(), chunkSize, overlap, chunks.size());
        return chunks;
    }

    /**
     * 在目标位置附近寻找合适的自然断点。
     * <p>
     * 从 idealEnd 位置向前搜索，优先选择句号、问号、感叹号等语句结束符，
     * 其次选择换行符，再次选择逗号、分号等子句分隔符。
     * 如果找不到合适的断点，则返回 idealEnd。
     * </p>
     *
     * @param text     原始文本
     * @param idealEnd 理想截断位置（chunkSize 边界）
     * @param start    当前窗口起始位置
     * @param overlap  重叠字符数
     * @return 实际截断位置
     */
    private int findBreakPoint(String text, int idealEnd, int start, int overlap) {
        // 搜索范围：至少保留 step 长度的内容，不能因向前搜索导致块过短
        int step = (idealEnd - start) - overlap; // 实际前进的步长
        int minPosition = start + Math.max(step / 2, 1); // 至少保留一半的步长

        // 第一优先级：句号、问号、感叹号（语句结束）
        int pos = findLastOf(text, idealEnd, minPosition, '.', '。', '!', '！', '?', '？');
        if (pos > minPosition) {
            return pos + 1; // 包含断点字符
        }

        // 第二优先级：换行符（段落结束）
        pos = findLastOf(text, idealEnd, minPosition, '\n');
        if (pos > minPosition) {
            return pos + 1;
        }

        // 第三优先级：分号（子句结束）
        pos = findLastOf(text, idealEnd, minPosition, ';', '；');
        if (pos > minPosition) {
            return pos + 1;
        }

        // 第四优先级：逗号
        pos = findLastOf(text, idealEnd, minPosition, ',', '，');
        if (pos > minPosition) {
            return pos + 1;
        }

        // 第五优先级：空格（单词边界）
        pos = findLastOf(text, idealEnd, minPosition, ' ');
        if (pos > minPosition) {
            return pos + 1;
        }

        // 找不到合适断点，按字符截断
        return idealEnd;
    }

    /**
     * 在指定范围内从后向前搜索任意一个目标字符。
     *
     * @param text       搜索文本
     * @param fromIndex  起始搜索位置（不含）
     * @param minIndex   最小搜索位置（含）
     * @param chars      目标字符列表
     * @return 找到的字符索引，未找到返回 -1
     */
    private int findLastOf(String text, int fromIndex, int minIndex, char... chars) {
        for (int i = fromIndex - 1; i >= minIndex; i--) {
            char c = text.charAt(i);
            for (char target : chars) {
                if (c == target) {
                    return i;
                }
            }
        }
        return -1;
    }
}