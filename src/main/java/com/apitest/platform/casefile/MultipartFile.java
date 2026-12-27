package com.apitest.platform.casefile;

/**
 * 用例里的一个 multipart 文件部件（内容为文本，写成 UTF-8 字节发送）。
 *
 * @param filename    表单里的文件名（决定被测服务按扩展名校验）
 * @param contentType 部件 Content-Type，如 application/pdf
 * @param content     文件内容（文本形式，支持 {{unique}} / {{var}} 占位符）
 */
public record MultipartFile(String filename, String contentType, String content) {
}
