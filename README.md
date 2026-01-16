# Metabase Informix Driver

## 0. Informix 介紹及驅動版本

### Informix 資料庫簡介
IBM Informix 是一款高性能的關聯式資料庫管理系統（RDBMS）。

### 目前使用的 Informix JDBC Driver 版本
本專案使用的 Informix JDBC Driver 版本資訊如下：

- **Group ID**: `com.ibm.informix`
- **Artifact ID**: `jdbc`
- **版本**: `4.50.11`

Maven 依賴配置：
```xml
<dependency>
    <groupId>com.ibm.informix</groupId>
    <artifactId>jdbc</artifactId>
    <version>4.50.11</version>
</dependency>
```

### 已測試的 Informix 資料庫版本

- Informix Dynamic Server 11.50.FC3
- Informix Dynamic Server 11.50.UC3

## 1. 建置 Driver

### 前置需求
- Java Development Kit (JDK) 21 或更高版本
- Clojure CLI tools
- Git（用於下載 Metabase 原始碼）

### Windows 系統建置步驟

1. 開啟 PowerShell 或 Windows Terminal
2. 切換到專案目錄：
   ```powershell
   cd /path/to/metabase-informix-driver
   ```

3. 執行建置腳本：
   ```powershell
   .\build.ps1
   ```

建置腳本會自動執行以下步驟：
- 檢查並下載 Metabase 原始碼（如果尚未存在）
- 編譯 Informix Driver
- 生成 JAR 檔案：`informix.metabase-driver.jar`

### Linux/macOS 系統建置步驟

1. 開啟終端機
2. 切換到專案目錄：
   ```bash
   cd /path/to/metabase-informix-driver
   ```

3. 執行建置腳本：
   ```bash
   chmod +x build.sh
   ./build.sh
   ```

### 建置輸出
建置成功後，會在專案根目錄下產生 `informix.metabase-driver.jar` 檔案。

## 2. 複製 Driver 到 Metabase

### 方法一：手動複製

1. 找到 Metabase 的 plugins 目錄：
   - **預設位置**（使用 JAR 啟動）：在 Metabase JAR 檔案的同級目錄下創建 `plugins` 資料夾
   - **Docker 環境**：通常掛載在 `/plugins` 目錄
   - **自定義位置**：通過 `MB_PLUGINS_DIR` 環境變數指定

2. 將建置好的 `informix.metabase-driver.jar` 複製到 plugins 目錄：
   ```powershell
   # Windows PowerShell 範例
   Copy-Item informix.metabase-driver.jar -Destination "C:\metabase\plugins\"
   ```

   ```bash
   # Linux/macOS 範例
   cp informix.metabase-driver.jar /path/to/metabase/plugins/
   ```

3. 重新啟動 Metabase 服務

### 方法二：Docker 環境部署

如果使用 Docker 運行 Metabase，可以將 driver 掛載到容器中：

```bash
docker run -d -p 3000:3000 \
  -v $(pwd)/informix.metabase-driver.jar:/plugins/informix.metabase-driver.jar \
  --name metabase \
  metabase/metabase
```

或在 docker-compose.yml 中配置：
```yaml
version: '3'
services:
  metabase:
    image: metabase/metabase
    ports:
      - "3000:3000"
    volumes:
      - ./informix.metabase-driver.jar:/plugins/informix.metabase-driver.jar
```

### 驗證安裝

1. 啟動 Metabase
2. 登入 Metabase 管理介面
3. 進入 **Admin** > **Databases** > **Add Database**
4. 在資料庫類型下拉選單中，應該能看到 **Informix** 選項
5. 填寫 Informix 資料庫連線資訊：
   - **Name**: 自定義連線名稱
   - **Host**: Informix 伺服器位址,預設為 `localhost`
   - **Port**: 預設為 1526
   - **Database name**: 資料庫名稱,預設為 `informix`
   - **INFORMIXSERVER**: Informix 伺服器名稱,預設為 `on_tcp`
   - **AdvancedOptions**: 可選的其他參數,例如 INFORMIXCONTIME,GL_DATE,NEWLOCALE,NEWCODESET,DB_LOCALE,CLIENT_LOCALE 等
   - **Username**: 使用者名稱,預設為 `informix`
   - **Password**: 密碼,預設為 `informix`

## 專案結構

```
metabase-informix-driver/
├── build.ps1                    # Windows 建置腳本
├── build.sh                     # Linux/macOS 建置腳本
├── deps.edn                     # Clojure 依賴配置
├── README.md                    # 專案說明文件
├── resources/
│   └── metabase-plugin.yaml    # Plugin 配置檔
├── src/
│   └── metabase/
│       └── driver/
│           └── informix.clj    # Informix Driver 實作
└── informix.metabase-driver.jar # 建置輸出（建置後產生）
```

## 故障排除

### 建置失敗
- 確認已安裝 Clojure CLI tools
- 確認已安裝 JDK 21 或更高版本
- 檢查網路連線是否正常（首次建置需下載依賴）

### Metabase 無法識別 Driver
- 確認 JAR 檔案已正確複製到 plugins 目錄
- 確認已重新啟動 Metabase
- 檢查 Metabase 日誌是否有錯誤訊息

### 連線失敗
- 確認 Informix 伺服器正在運行
- 確認網路連線和防火牆設定
- 確認使用者名稱和密碼正確
- 確認資料庫名稱正確

## 授權
請參照 Metabase 和 IBM Informix JDBC Driver 的相關授權條款。
