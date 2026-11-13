package cc.thonly.horainingyoubot.service;

import org.springframework.stereotype.Service;

/**
 * {@code assets/} 目录的读写入口。
 *
 * <p>实现已抽取到 {@link LocalFileStore}，此处仅绑定根目录。</p>
 */
@Service
public class AssetsManagerImpl extends LocalFileStore {

    public AssetsManagerImpl() {
        super("./assets");
    }
}
