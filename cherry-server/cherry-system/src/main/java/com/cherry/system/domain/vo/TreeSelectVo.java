package com.cherry.system.domain.vo;

import java.util.List;

/**
 * 树选择 VO（§8 treeselect）：菜单/部门树下拉用，平铺 {@code {id, label, children}}。
 */
public record TreeSelectVo(Long id, String label, List<TreeSelectVo> children) {
}
