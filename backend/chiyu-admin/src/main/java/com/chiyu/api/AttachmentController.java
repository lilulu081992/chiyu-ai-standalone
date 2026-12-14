package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.clinic.AttachmentService;
import com.chiyu.common.R;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** 病历影像资料：根尖片 / 全景片 / CBCT / 口内照。 */
@Tag(name = "病历影像")
@RestController
@RequestMapping("/api/v1/clinic/attachments")
public class AttachmentController {

    private final AttachmentService service;

    public AttachmentController(AttachmentService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.CLINIC_RECORD_VIEW)
    @GetMapping
    public R<List<AttachmentService.AttachmentView>> list(@RequestParam(required = false) Long patientId,
                                                          @RequestParam(required = false) Long recordId) {
        return R.ok(service.list(patientId, recordId));
    }

    @RequiresPerm(Perm.CLINIC_RECORD_MANAGE)
    @Audited(action = "CLINIC_IMAGE_UPLOAD", targetType = "RECORD_ATTACHMENT")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<AttachmentService.AttachmentView> upload(@RequestParam("file") MultipartFile file,
                                                      @RequestParam("patientId") Long patientId,
                                                      @RequestParam(required = false) Long recordId,
                                                      @RequestParam(required = false) String category) {
        return R.ok(service.upload(file, patientId, recordId, category));
    }

    /**
     * 批量上传：多选一次拍完的片子（全景片 + 口内照常常一起传）。
     * 单文件失败只记录原因，不打断整批，前端可据此逐条提示。
     */
    @RequiresPerm(Perm.CLINIC_RECORD_MANAGE)
    @Audited(action = "CLINIC_IMAGE_UPLOAD_BATCH", targetType = "RECORD_ATTACHMENT")
    @PostMapping(value = "/batch", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<AttachmentService.BatchResult> uploadBatch(@RequestParam("files") List<MultipartFile> files,
                                                        @RequestParam("patientId") Long patientId,
                                                        @RequestParam(required = false) Long recordId,
                                                        @RequestParam(required = false) String category) {
        return R.ok(service.uploadBatch(files, patientId, recordId, category));
    }

    /**
     * 影像不落 nginx 静态目录、也不对外暴露 OSS 地址：片子属于病历，必须走鉴权，
     * 不能被猜路径拖走。每次请求都由后端按租户 + 权限校验后再从存储里取流。
     */
    @RequiresPerm(Perm.CLINIC_RECORD_VIEW)
    @GetMapping("/{id}/file")
    public ResponseEntity<Resource> file(@PathVariable Long id) {
        AttachmentService.AttachmentFile f = service.load(id);
        var meta = f.meta();
        String contentType = meta.getContentType() == null
                ? MediaType.APPLICATION_OCTET_STREAM_VALUE : meta.getContentType();
        boolean inline = contentType.startsWith("image/") || "application/pdf".equals(contentType);
        ContentDisposition disposition = (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(meta.getFileName(), StandardCharsets.UTF_8)
                .build();
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, contentType)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                // 严格禁止浏览器猜类型，否则一份伪装成图片的 HTML 就能在这个域里执行
                .header("X-Content-Type-Options", "nosniff")
                // 敏感影像只允许浏览器私有缓存，避免代理服务器留存
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=300");
        if (f.size() > 0) {
            builder.contentLength(f.size());
        }
        return builder.body(new InputStreamResource(f.stream()));
    }

    @RequiresPerm(Perm.CLINIC_RECORD_MANAGE)
    @Audited(action = "CLINIC_IMAGE_DELETE", targetType = "RECORD_ATTACHMENT", targetIdArg = 0)
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
