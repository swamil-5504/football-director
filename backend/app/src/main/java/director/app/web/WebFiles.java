package director.app.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.*;
import org.springframework.web.servlet.resource.PathResourceResolver;

import java.io.IOException;
import java.nio.file.Path;

/** Friends open the finished screens straight from the game server. During development Vite does this instead. */
@Configuration
class WebFiles implements WebMvcConfigurer {
    private final String dir;

    WebFiles(@Value("${WEB_DIR:}") String dir) { this.dir = dir; }

    @Override public void addResourceHandlers(ResourceHandlerRegistry r) {
        if (dir.isBlank()) return;
        r.addResourceHandler("/**").addResourceLocations(Path.of(dir).toAbsolutePath().toUri().toString()).resourceChain(true).addResolver(new PathResourceResolver() {
            /** Addresses inside the game all start from the same page. */
            @Override protected Resource getResource(String path, Resource location) throws IOException {
                Resource x = super.getResource(path, location);
                return x != null ? x : path.startsWith("api/") || path.startsWith("media/") || path.contains(".") ? null : super.getResource("index.html", location);
            }
        });
    }

    @Override public void addViewControllers(ViewControllerRegistry r) { if (!dir.isBlank()) r.addViewController("/").setViewName("forward:/index.html"); }
}
