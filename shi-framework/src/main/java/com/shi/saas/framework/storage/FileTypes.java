package com.shi.saas.framework.storage;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 文件类型判定:扩展名 → Content-Type + <b>魔数校验</b>。
 *
 * <p>只信任扩展名是不够的:把 {@code .exe} 改名成 {@code .pdf} 一样能上传成功,之后如果有人用图片预览接口把它内联打开,
 * 就多了一条攻击路径。这里在写入前读取文件头,要求"内容签名与扩展名一致",不一致直接 415。
 * 内容类型由服务端判定并落库,不使用浏览器上报的 {@code Content-Type}。
 */
public final class FileTypes {

    private static final int HEAD_SIZE = 64;
    private static final Pattern EXTENSION = Pattern.compile("[a-z0-9]{1,16}");

    /** 允许内联展示(而不是强制下载)的类型:图片与 PDF。svg / html 明确不在其中。 */
    private static final Set<String> INLINE_SAFE = Set.of(
            "image/jpeg", "image/png", "image/gif", "image/webp", "image/bmp", "application/pdf");

    private static final List<Signature> SIGNATURES = List.of(
            new Signature("image/jpeg", 0, new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
            new Signature("image/png", 0, new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A}),
            new Signature("image/gif", 0, new byte[]{0x47, 0x49, 0x46, 0x38}),
            new Signature("image/bmp", 0, new byte[]{0x42, 0x4D}),
            new Signature("image/webp", 8, new byte[]{0x57, 0x45, 0x42, 0x50}),
            new Signature("application/pdf", 0, new byte[]{0x25, 0x50, 0x44, 0x46, 0x2D}),
            new Signature("application/zip", 0, new byte[]{0x50, 0x4B, 0x03, 0x04}),
            new Signature("application/x-ole-storage", 0, new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0}),
            new Signature("application/x-7z-compressed", 0, new byte[]{0x37, 0x7A, (byte) 0xBC, (byte) 0xAF, 0x27, 0x1C}),
            new Signature("application/x-rar-compressed", 0, new byte[]{0x52, 0x61, 0x72, 0x21, 0x1A, 0x07}),
            new Signature("video/mp4", 4, new byte[]{0x66, 0x74, 0x79, 0x70}),
            new Signature("audio/wav", 8, new byte[]{0x57, 0x41, 0x56, 0x45}),
            new Signature("audio/mpeg", 0, new byte[]{0x49, 0x44, 0x33}));

    private FileTypes() {
    }

    /** 取小写扩展名(不含点);名字没有扩展名或扩展名形状不合法时返回空。 */
    public static Optional<String> extensionOf(String fileName) {
        if (fileName == null) {
            return Optional.empty();
        }
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return Optional.empty();
        }
        String extension = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        return EXTENSION.matcher(extension).matches() ? Optional.of(extension) : Optional.empty();
    }

    /**
     * 读取文件头并把流复位,供后续写入使用。
     *
     * @param in 必须支持 mark/reset(调用方用 {@link BufferedInputStream} 包装)
     */
    public static byte[] head(BufferedInputStream in) throws IOException {
        in.mark(HEAD_SIZE);
        byte[] head = new byte[HEAD_SIZE];
        int read = 0;
        while (read < HEAD_SIZE) {
            int n = in.read(head, read, HEAD_SIZE - read);
            if (n < 0) {
                break;
            }
            read += n;
        }
        in.reset();
        return Arrays.copyOf(head, read);
    }

    /**
     * 校验内容与扩展名一致,返回服务端认定的 Content-Type。
     *
     * @throws ShiException 415:内容与扩展名不符,或类型不在支持范围内
     */
    public static String requireConsistent(String extension, byte[] head) {
        String sniffed = sniff(head);
        String expected = signatureTypeOf(extension);
        if (expected == null) {
            // 文本类没有固定签名:不允许出现 NUL(二进制),也不允许"看起来是别的已知格式"
            if (sniffed != null || containsNul(head)) {
                throw mismatch(extension);
            }
            return contentTypeOf(extension);
        }
        boolean matched = "audio/mpeg".equals(expected)
                ? "audio/mpeg".equals(sniffed) || isMpegFrame(head)
                : expected.equals(sniffed);
        if (!matched) {
            throw mismatch(extension);
        }
        return contentTypeOf(extension);
    }

    /** 是否允许在浏览器内联打开(其余类型一律 attachment)。 */
    public static boolean inlineSafe(String contentType) {
        return contentType != null && INLINE_SAFE.contains(baseType(contentType));
    }

    /** 扩展名对应的标准 Content-Type。未知扩展名抛 415,避免"存了但没人知道怎么打开"。 */
    public static String contentTypeOf(String extension) {
        return switch (extension) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            case "bmp" -> "image/bmp";
            case "pdf" -> "application/pdf";
            case "txt" -> "text/plain;charset=UTF-8";
            case "csv" -> "text/csv;charset=UTF-8";
            case "md" -> "text/markdown;charset=UTF-8";
            case "doc" -> "application/msword";
            case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xls" -> "application/vnd.ms-excel";
            case "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "ppt" -> "application/vnd.ms-powerpoint";
            case "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            case "zip" -> "application/zip";
            case "7z" -> "application/x-7z-compressed";
            case "rar" -> "application/x-rar-compressed";
            case "mp3" -> "audio/mpeg";
            case "mp4" -> "video/mp4";
            case "wav" -> "audio/wav";
            default -> throw new ShiException(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE, "不支持的文件类型:." + extension);
        };
    }

    // ------------------------------------------------------------------ 内部

    /** 扩展名声明的签名类型;返回 null 表示文本类,不做签名校验。 */
    private static String signatureTypeOf(String extension) {
        return switch (extension) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            case "bmp" -> "image/bmp";
            case "pdf" -> "application/pdf";
            // OOXML(docx/xlsx/pptx)本质是 zip 容器
            case "docx", "xlsx", "pptx", "zip" -> "application/zip";
            case "doc", "xls", "ppt" -> "application/x-ole-storage";
            case "7z" -> "application/x-7z-compressed";
            case "rar" -> "application/x-rar-compressed";
            case "mp3" -> "audio/mpeg";
            case "mp4" -> "video/mp4";
            case "wav" -> "audio/wav";
            // txt / csv / md:文本没有固定签名
            default -> null;
        };
    }

    private static String sniff(byte[] head) {
        for (Signature signature : SIGNATURES) {
            if (signature.matches(head)) {
                return signature.contentType();
            }
        }
        return null;
    }

    /** MPEG 音频帧同步头(没有 ID3 标签的 mp3)。 */
    private static boolean isMpegFrame(byte[] head) {
        return head.length >= 2 && (head[0] & 0xFF) == 0xFF && (head[1] & 0xE0) == 0xE0;
    }

    private static boolean containsNul(byte[] head) {
        for (byte b : head) {
            if (b == 0) {
                return true;
            }
        }
        return false;
    }

    private static String baseType(String contentType) {
        int semicolon = contentType.indexOf(';');
        return (semicolon < 0 ? contentType : contentType.substring(0, semicolon)).trim().toLowerCase(Locale.ROOT);
    }

    private static ShiException mismatch(String extension) {
        return new ShiException(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE,
                "文件内容与扩展名 ." + extension + " 不符,已拒绝上传");
    }

    private record Signature(String contentType, int offset, byte[] magic) {

        boolean matches(byte[] head) {
            if (head.length < offset + magic.length) {
                return false;
            }
            for (int i = 0; i < magic.length; i++) {
                if (head[offset + i] != magic[i]) {
                    return false;
                }
            }
            return true;
        }
    }
}
