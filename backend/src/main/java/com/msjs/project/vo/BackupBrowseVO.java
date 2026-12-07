package com.msjs.project.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 备份目录浏览结果
 */
@Data
@Schema(description = "备份目录浏览结果")
public class BackupBrowseVO implements Serializable {

    @Schema(description = "当前目录绝对路径")
    private String currentPath;

    @Schema(description = "上级目录绝对路径，已到根目录时为 null")
    private String parentPath;

    @Schema(description = "备份根目录绝对路径（作为默认保存路径）")
    private String defaultPath;

    @Schema(description = "当前目录下的子目录")
    private List<DirItem> dirs;

    @Schema(description = "服务器磁盘根目录列表（用于切换磁盘）")
    private List<String> roots;

    /**
     * 子目录项
     */
    @Data
    @Schema(description = "子目录项")
    public static class DirItem implements Serializable {

        @Schema(description = "目录名称")
        private String name;

        @Schema(description = "目录绝对路径")
        private String path;
    }
}
