package com.chiyu;

import com.chiyu.clinic.AttachmentService;
import com.chiyu.common.BizException;
import com.chiyu.domain.RecordAttachment;
import com.chiyu.repository.RecordAttachmentMapper;
import com.chiyu.storage.LocalObjectStorage;
import com.chiyu.storage.ObjectStorage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 从本机磁盘切到 OSS 之后，历史片子仍躺在卷里。
 * 读取必须先问 OSS，miss 再回退本机，否则上线当天所有老病历的片子都会「不存在」。
 */
@DisplayName("影像存储：OSS 为主、本机磁盘兜底")
class AttachmentStorageFallbackTest {

    private static final String KEY = "1001/9601/202612/abc.png";
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3};

    @TempDir
    Path tmp;

    /** OSS 替身：可以设定命中的对象，也可以整体不可用。 */
    private static class FakeOss implements ObjectStorage {
        byte[] data;

        @Override
        public String kind() {
            return "oss";
        }

        @Override
        public void put(String key, byte[] bytes, String contentType) {
            data = bytes;
        }

        @Override
        public InputStream openStream(String key) {
            return data == null ? null : new ByteArrayInputStream(data);
        }

        @Override
        public void delete(String key) {
            data = null;
        }

        @Override
        public boolean exists(String key) {
            return data != null;
        }
    }

    private AttachmentService service(ObjectStorage primary, LocalObjectStorage local, RecordAttachment att) {
        RecordAttachmentMapper mapper = mock(RecordAttachmentMapper.class);
        when(mapper.selectById(1L)).thenReturn(att);
        return new AttachmentService(mapper, null, null, primary, local, 20L * 1024 * 1024);
    }

    private RecordAttachment record() {
        RecordAttachment a = new RecordAttachment();
        a.setId(1L);
        a.setTenantId(1001L);
        a.setClinicPatientId(9601L);
        a.setStorageKey(KEY);
        a.setContentType("image/png");
        a.setFileName("旧片子.png");
        a.setSizeBytes((long) PNG.length);
        a.setDeleted(0);
        return a;
    }

    @Test
    @DisplayName("OSS 里没有、本机有：回退读到，老片子不会失效")
    void fallsBackToLocalDisk() throws Exception {
        LocalObjectStorage local = new LocalObjectStorage(tmp.toString());
        local.put(KEY, PNG, "image/png");

        AttachmentService svc = service(new FakeOss(), local, record());
        var f = svc.load(1L);
        try (InputStream in = f.stream()) {
            assertThat(in.readAllBytes()).isEqualTo(PNG);
        }
        assertThat(f.size()).isEqualTo(PNG.length);
    }

    @Test
    @DisplayName("OSS 命中时以 OSS 为准，不会再读本机")
    void prefersPrimary() throws Exception {
        LocalObjectStorage local = new LocalObjectStorage(tmp.toString());
        byte[] stale = "旧版本".getBytes(StandardCharsets.UTF_8);
        local.put(KEY, stale, "image/png");

        FakeOss oss = new FakeOss();
        oss.data = PNG;

        AttachmentService svc = service(oss, local, record());
        try (InputStream in = svc.load(1L).stream()) {
            assertThat(in.readAllBytes()).isEqualTo(PNG);
        }
    }

    @Test
    @DisplayName("两边都没有：明确报不存在，而不是返回空流")
    void bothMissing() {
        LocalObjectStorage local = new LocalObjectStorage(tmp.toString());
        AttachmentService svc = service(new FakeOss(), local, record());

        assertThatThrownBy(() -> svc.load(1L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("影像文件不存在");
    }

    @Test
    @DisplayName("已软删的影像不允许下载")
    void deletedIsRejected() {
        RecordAttachment att = record();
        att.setDeleted(1);
        LocalObjectStorage local = new LocalObjectStorage(tmp.toString());
        local.put(KEY, PNG, "image/png");

        assertThatThrownBy(() -> service(new FakeOss(), local, att).load(1L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已删除");
    }

    @Test
    @DisplayName("切换到 OSS 后 storageKind 如实反映落点，便于排查「新片去哪了」")
    void reportsStorageKind() {
        LocalObjectStorage local = new LocalObjectStorage(tmp.toString());
        assertThat(service(new FakeOss(), local, record()).storageKind()).isEqualTo("oss");
        assertThat(service(local, local, record()).storageKind()).isEqualTo("local");
    }
}
