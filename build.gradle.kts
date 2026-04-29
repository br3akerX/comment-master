import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/**
 *
/* COMMENT_MASTER_START docId=txt-adf94942c5209781dda5dd33 blockId=block-a000bc98-327e-4d7e-81c2-69495de442dc page=9/75479 offset=40
 * file=《修罗天帝》（校对版全本）作者：实验小白鼠.txt
 * COMMENT_MASTER_CONTENT
 * ����Ů������Į�����������ͷŵ�����Խ��Խǿ���·�һ����ʯ����
 * ���������������ϡ�
 * �������ٽ�İٽ��ٽ���ٽ��
 * ������������վ�ţ���ǿ���ţ��۾�ֱֱ������ǰ�ĳ��ϣ������˰ٽ�
 * ��ѹ����ȫ���������忪ʼ������˫�ۿ�ʼ���죬��������Ⱥ����Ѫ��
 * COMMENT_MASTER_END */
 */

plugins {
    kotlin("jvm") version "2.3.10"
    id("org.jetbrains.intellij.platform") version "2.14.0"
}

group = "com.kniok"
version = "0.1.1"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        local("/Users/wuyuhan/Applications/IntelliJ IDEA.app")
        pluginVerifier()
        zipSigner()
    }

    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:6.0.3")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.add("-Xjvm-default=all")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

intellijPlatform {
    pluginConfiguration {
        name = "Comment Master"
        version = project.version.toString()

        ideaVersion {
            sinceBuild = "261"
        }

        vendor {
            name = "kniok"
        }

        description = """
            将 TXT 文件导入为托管的分页代码注释块，通过全局设置管理 TXT 缓存、阅读进度、分页规则、自动翻页和老板键模板。
        """.trimIndent()

        changeNotes = """
            支持 TXT 导入、托管注释块、全局 TXT 缓存与阅读进度、固定分页配置、自动翻页开关、书名编辑，以及阅读模式下的翻页导航和老板键隐藏/恢复。
        """.trimIndent()
    }
}

tasks {
    test {
        useJUnitPlatform()
    }
}
