package com.redisai.core.rag;

import lombok.extern.slf4j.Slf4j;
import org.apache.tika.exception.TikaException;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.parser.Parser;
import org.apache.tika.sax.BodyContentHandler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;
import org.xml.sax.SAXException;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * 通用文档解析器。
 * <p>
 * 基于 Apache Tika 实现，支持自动检测并提取 PDF、Word（.docx）、
 * Markdown（.md）、TXT、HTML 等 1000+ 种文件格式的纯文本内容。
 * Tika 的 {@link AutoDetectParser} 会根据文件内容（而非扩展名）
 * 自动识别格式，确保解析准确性。
 * </p>
 *
 * <h3>使用示例</h3>
 * <pre>{@code
 * @Autowired
 * private DocumentParser documentParser;
 *
 * String text = documentParser.parse("/docs/redis-guide.pdf");
 * }</pre>
 *
 * <h3>依赖说明</h3>
 * <p>
 * 本类依赖 {@code tika-core} 和 {@code tika-parsers-standard-package}，
 * 两者均为 optional 依赖。如果项目未引入 Tika，Spring 不会创建此 Bean。
 * </p>
 *
 * <h3>限制</h3>
 * <ul>
 *   <li>当前不限制文件大小，解析超大文件可能占用较多内存</li>
 *   <li>解析结果仅提取文本，不保留原始格式、图片、表格结构</li>
 * </ul>
 *
 * @since 1.0.0
 */
@Slf4j
@Component
@ConditionalOnClass(name = "org.apache.tika.exception.TikaException")
public class DocumentParser {

    /** 解析文本的最大字符数限制（-1 表示无限制），防止超大文件导致 OOM */
    private static final int MAX_CHARACTERS = 10_000_000;

    /**
     * 解析文档，提取纯文本内容。
     * <p>
     * 使用 Apache Tika 的 {@link AutoDetectParser} 自动检测文件类型，
     * 并提取其纯文本内容。支持 PDF、Word（.docx）、Markdown（.md）、
     * TXT、HTML 等常见格式。
     * </p>
     *
     * @param filePath 文档文件的绝对路径（如 {@code C:/docs/redis-guide.pdf}）
     * @return 文档的纯文本内容
     * @throws IOException 文件不存在、读取失败或格式不支持时抛出
     */
    public String parse(String filePath) throws IOException {
        if (filePath == null || filePath.isBlank()) {
            throw new IOException("文件路径不能为空");
        }

        File file = new File(filePath);
        if (!file.exists()) {
            throw new IOException("文件不存在: " + filePath);
        }
        if (!file.isFile()) {
            throw new IOException("路径不是文件: " + filePath);
        }
        if (!file.canRead()) {
            throw new IOException("文件不可读: " + filePath);
        }

        log.debug("开始解析文档: {}", filePath);

        Parser parser = new AutoDetectParser();
        BodyContentHandler handler = new BodyContentHandler(MAX_CHARACTERS);
        Metadata metadata = new Metadata();
        ParseContext context = new ParseContext();

        try (InputStream inputStream = new FileInputStream(file)) {
            parser.parse(inputStream, handler, metadata, context);
            String content = handler.toString();
            log.debug("文档解析完成: {}, 提取文本长度: {} 字符", filePath, content.length());
            return content;
        } catch (SAXException e) {
            throw new IOException("文档解析失败（XML/SAX 错误）: " + filePath + " - " + e.getMessage(), e);
        } catch (TikaException e) {
            throw new IOException("文档解析失败（Tika 错误，可能格式不支持）: " + filePath + " - " + e.getMessage(), e);
        } catch (IOException e) {
            throw new IOException("文档读取失败: " + filePath + " - " + e.getMessage(), e);
        } catch (Exception e) {
            throw new IOException("文档解析时发生未知错误: " + filePath + " - " + e.getMessage(), e);
        }
    }
}