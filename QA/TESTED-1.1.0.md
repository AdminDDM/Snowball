# Snowball 1.1.0
- Paper 26.2 build 135, JDK 25.
- Проверены упаковка исходной PNG в `icon.png` и новые реквизиты в `config.yml` и `plugin.yml`.
- При запуске старый настроенный файл `plugins/SnowRoller/config.yml` был скопирован с новым заголовком; его исходник остался побайтно неизменным. `QA/LegacyConfigTest.java` дополнительно проверяет, что существующий конфиг Snowball не перезаписывается.
