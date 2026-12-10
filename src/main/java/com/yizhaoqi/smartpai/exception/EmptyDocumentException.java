package com.yizhaoqi.smartpai.exception;

/**
 * 文档没有解析出任何分块（空文件、损坏文件、扫描件无文字层）。
 *
 * <p>这类失败重试多少次结果都一样，后台任务遇到应直接标记失败，不做重试。
 */
public class EmptyDocumentException extends RuntimeException {

    public EmptyDocumentException(String message) {
        super(message);
    }
}
