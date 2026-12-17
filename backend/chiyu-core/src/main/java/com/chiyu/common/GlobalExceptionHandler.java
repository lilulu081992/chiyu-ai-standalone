package com.chiyu.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final long maxUploadBytes;

    public GlobalExceptionHandler(@Value("${chiyu.storage.max-bytes:20971520}") long maxUploadBytes) {
        this.maxUploadBytes = maxUploadBytes;
    }

    @ExceptionHandler(BizException.class)
    public ResponseEntity<R<Void>> handleBiz(BizException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(R.fail(e.getCode(), e.getMessage()));
    }

    /**
     * 上传超限在进 Controller 之前就由 Servlet 容器抛出，默认会落到兜底的 500「服务内部错误」，
     * 前端只能干瞪眼。这里翻译成能指导操作的话。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<R<Void>> handleUploadTooLarge(MaxUploadSizeExceededException e) {
        long mb = Math.max(1, maxUploadBytes / 1024 / 1024);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(R.fail(400, "文件太大，单个影像不能超过 " + mb + "MB，一次上传总量不能超过 "
                        + (mb * 3) + "MB。CBCT 请压缩或分卷导出后再上传"));
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MissingServletRequestPartException.class})
    public ResponseEntity<R<Void>> handleMissingParam(Exception e) {
        String name;
        if (e instanceof MissingServletRequestParameterException p) {
            name = p.getParameterName();
        } else {
            name = ((MissingServletRequestPartException) e).getRequestPartName();
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(R.fail(400, "缺少必要参数：" + name));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<R<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(R.fail(400, "参数 " + e.getName() + " 格式不正确"));
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<R<Void>> handleMultipart(MultipartException e) {
        log.warn("文件上传解析失败：{}", e.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(R.fail(400, "文件上传失败，请确认文件完整后重试"));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<R<Void>> handleUnreadable(HttpMessageNotReadableException e) {
        // R6-P1-8：严格日期校验的可读提示原样带给调用方，其它解析失败仍用通用文案
        String detail = null;
        Throwable cur = e;
        while (cur != null) {
            if (cur instanceof com.fasterxml.jackson.databind.JsonMappingException jme
                    && jme.getOriginalMessage() != null
                    && jme.getOriginalMessage().startsWith("日期格式应为")) {
                detail = jme.getOriginalMessage();
                break;
            }
            cur = cur.getCause();
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(R.fail(400, detail != null ? detail : "请求内容格式不正确"));
    }

    /**
     * Content-Type 与接口不匹配（典型场景：调用方没设头，默认按表单提交，而接口只收 JSON）。
     * 这类请求进不了 Controller，Spring 抛的是 415，若不单独接住会被兜底分支变成 500，
     * 调用方只看到「服务内部错误」，根本不知道是请求头的问题。
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<R<Void>> handleMediaType(HttpMediaTypeNotSupportedException e) {
        String got = e.getContentType() == null ? "未指定" : e.getContentType().toString();
        // R4-07：从异常里读接口真实支持的 Content-Type，不再硬编码 application/json。
        // 上传/还原接口期望 multipart/form-data，旧文案让调用方反复确认 json 头仍失败。
        String expected;
        try {
            var supported = e.getSupportedMediaTypes();
            if (supported != null && !supported.isEmpty()) {
                expected = String.join(" 或 ", supported.stream()
                        .map(m -> m.getType() + "/" + m.getSubtype()).toList());
            } else {
                expected = "application/json";
            }
        } catch (Exception ex) {
            expected = "application/json";
        }
        String advice = expected.contains("multipart")
                ? "请在表单中选择文件后提交"
                : "请带上请求头 Content-Type: " + expected;
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(R.fail(415, "不支持的请求类型（Content-Type: " + got
                        + "），该接口只接受 " + expected + "，" + advice));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<R<Void>> handleMethod(HttpRequestMethodNotSupportedException e) {
        String supported = e.getSupportedMethods() == null ? ""
                : "，支持：" + String.join("/", e.getSupportedMethods());
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(R.fail(405, "该接口不支持 " + e.getMethod() + " 方法" + supported));
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<R<Void>> handleNotAcceptable(HttpMediaTypeNotAcceptableException e) {
        return ResponseEntity.status(HttpStatus.NOT_ACCEPTABLE)
                .body(R.fail(406, "客户端不接受该接口返回的内容类型"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<R<Void>> handleValidation(MethodArgumentNotValidException e) {
        FieldError first = e.getBindingResult().getFieldErrors().stream().findFirst().orElse(null);
        String msg = first == null ? "参数校验失败" : first.getField() + " " + first.getDefaultMessage();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(R.fail(400, msg));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<R<Void>> handleDuplicate(DuplicateKeyException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(R.fail(409, "数据已存在，请勿重复提交"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<R<Void>> handleNotFound(NoResourceFoundException e) {
        // 管理端与患者端分开部署后，访问到另一个应用的路径是正常现象（比如扫描器），
        // 必须返回 404 而不是 500，否则监控与访问日志会被无意义的异常刷屏
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(R.fail(404, "接口不存在"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<R<Void>> handleOther(Exception e) {
        // Spring MVC 自身还有一批协议级异常（缺路径变量、参数校验、406 之外的协商失败等），
        // 它们都实现了 ErrorResponse 且自带正确状态码。兜底分支如果一律吞成 500，
        // 调用方就会把「请求写错了」误当成「服务端挂了」，所以这里按 4xx 原样返回。
        if (e instanceof ErrorResponse er && er.getStatusCode().is4xxClientError()) {
            HttpStatusCode status = er.getStatusCode();
            log.warn("请求不合法（{}）{}", status.value(), e.getMessage());
            return ResponseEntity.status(status)
                    .body(R.fail(status.value(), "请求不合法：" + e.getClass().getSimpleName()));
        }
        log.error("未处理异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(R.fail(500, "服务内部错误"));
    }
}
