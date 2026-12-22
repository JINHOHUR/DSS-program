package kr.co.dss.biz.web;

import kr.co.dss.biz.BizType;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.format.FormatterRegistry;
import org.springframework.lang.NonNull;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 주소의 fx / dm 을 업무구분으로 바꾼다 */
@Configuration
public class WebConfig implements WebMvcConfigurer {
    @Override
    public void addFormatters(@NonNull FormatterRegistry registry) {
        registry.addConverter(new Converter<String, BizType>() {
            @Override public BizType convert(@NonNull String source) { return BizType.of(source); }
        });
    }
}
