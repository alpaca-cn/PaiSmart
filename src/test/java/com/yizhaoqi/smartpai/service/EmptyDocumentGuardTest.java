package com.yizhaoqi.smartpai.service;

import com.yizhaoqi.smartpai.client.EmbeddingClient;
import com.yizhaoqi.smartpai.exception.EmptyDocumentException;
import com.yizhaoqi.smartpai.model.DocumentVector;
import com.yizhaoqi.smartpai.repository.DocumentVectorRepository;
import com.yizhaoqi.smartpai.repository.FileUploadRepository;
import com.yizhaoqi.smartpai.service.contextual.ChunkContextService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.SliceImpl;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 回归测试：文档解析出 0 个分块时必须抛 EmptyDocumentException，
 * 不能只打一条 WARN 就当作成功（否则前端显示"已完成"但检索不到任何内容）。
 */
@ExtendWith(MockitoExtension.class)
class EmptyDocumentGuardTest {

    @Mock
    private EmbeddingClient embeddingClient;
    @Mock
    private ElasticsearchService elasticsearchService;
    @Mock
    private DocumentVectorRepository documentVectorRepository;
    @Mock
    private ModelProviderConfigService modelProviderConfigService;
    @Mock
    private ChunkContextService chunkContextService;
    @Mock
    private FileUploadRepository fileUploadRepository;

    @InjectMocks
    private VectorizationService vectorizationService;

    @Test
    @DisplayName("没有分块时抛 EmptyDocumentException，而不是静默成功")
    void throwsWhenNoChunks() {
        ModelProviderConfigService.ActiveProviderView provider =
                new ModelProviderConfigService.ActiveProviderView(
                        "aliyun", "DashScope", "openai-compatible",
                        "https://example.invalid", "text-embedding-v4", "key", 2048);
        when(modelProviderConfigService.getActiveProvider(ModelProviderConfigService.SCOPE_EMBEDDING))
                .thenReturn(provider);
        when(documentVectorRepository.findByFileMd5OrderByChunkIdAsc(eq("md5-1"), any(Pageable.class)))
                .thenReturn(new SliceImpl<DocumentVector>(List.of(), PageRequest.of(0, 10), false));
        when(fileUploadRepository.findFirstByFileMd5AndUserIdOrderByCreatedAtDesc("md5-1", "3"))
                .thenReturn(Optional.empty());
        when(fileUploadRepository.findFirstByFileMd5OrderByCreatedAtDesc("md5-1"))
                .thenReturn(Optional.empty());

        assertThrows(EmptyDocumentException.class,
                () -> vectorizationService.vectorizeWithUsage("md5-1", "3", "default", false, "3"));
    }
}
