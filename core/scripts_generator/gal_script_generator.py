import os
import re
import sys
import io

# 获取当前脚本的绝对路径
current_script_path = os.path.abspath(__file__)
# 获取当前脚本所在的目录（scripts_generator）
current_dir = os.path.dirname(current_script_path)
# 向上回溯3级目录，到达ArkSpeaking根目录
# 回溯逻辑：scripts_generator → core → Galgame → ArkSpeaking
ark_speaking_path = os.path.abspath(os.path.join(current_dir, '../../../'))
# ========== 关键修改部分结束 ==========

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8')
sys.stderr = io.TextIOWrapper(sys.stderr.buffer, encoding='utf-8')

# 强制将根目录加入sys.path最前面（确保优先级最高）
if ark_speaking_path not in sys.path:
     sys.path.insert(0, ark_speaking_path)
#
# # 调试：打印关键路径（验证用）
# print("当前脚本路径：", current_script_path)
# print("计算的ArkSpeaking路径：", ark_speaking_path)
# print("Galgame模块是否存在：", os.path.exists(os.path.join(ark_speaking_path, "Galgame")))
# print("PaperParser文件是否存在：", os.path.exists(os.path.join(ark_speaking_path, "Galgame/core/parser/paper_parser.py")))
# print("sys.path前3项：", sys.path[:3])

# 后续的导入语句
import json
from dotenv import load_dotenv
from openai import OpenAI
from Galgame.core.parser.paper_parser import PaperParser

# 加载环境变量
load_dotenv(os.path.join(os.path.dirname(__file__), '../../../.env'))


def _create_client():
    """创建 AI 客户端。
    优先使用后端注入的环境变量（ARKSPEAKING_*，来自系统设置 data/settings.json，
    支持任意 OpenAI 兼容服务商），否则回退到 .env 的 DEEPSEEK_API_KEY。"""
    api_key = os.getenv("ARKSPEAKING_API_KEY", "").strip()
    base_url = os.getenv("ARKSPEAKING_BASE_URL", "").strip()
    model = os.getenv("ARKSPEAKING_MODEL", "").strip()
    if api_key:
        if base_url:
            return OpenAI(api_key=api_key, base_url=base_url), model or "glm-4.6"
        return OpenAI(api_key=api_key, base_url="https://api.deepseek.com/v1"), model or "deepseek-chat"
    # 回退：.env 中的 DeepSeek 配置
    ds_key = os.getenv("DEEPSEEK_API_KEY")
    if ds_key:
        return OpenAI(api_key=ds_key, base_url="https://api.deepseek.com/v1"), "deepseek-chat"
    return None, None


_client, _model = _create_client()



class GalScriptGenerator:
    """GAL游戏生成器（格式合规+内容丰富+自然对话）"""

    def __init__(self):
        # AI客户端：优先用后端注入的环境变量（任意OpenAI兼容服务商），回退到.env的DeepSeek
        self.client = _client
        self.model_name = _model
        self.deepseek_api_key = os.getenv("DEEPSEEK_API_KEY") or os.getenv("ARKSPEAKING_API_KEY")

        # 角色提示词目录
        self.character_prompt_root = os.path.join(os.path.dirname(__file__))

    def _load_assets_manifest(self) -> dict:
        """读取 WebGAL 素材清单（assets_manifest.json），返回可用资源"""
        manifest_path = os.path.join(
            os.path.dirname(__file__), '../../WebGAL/packages/webgal/public/game/assets_manifest.json')
        try:
            with open(manifest_path, 'r', encoding='utf-8') as f:
                return json.load(f)
        except Exception:
            # 清单缺失时返回默认资源
            return {
                'figures': ['stand.png', 'stand2.png'],
                'backgrounds': ['bg.png'],
                'bgm': ['s_Title.mp3'],
                'effects': ['rain', 'snow', 'heavySnow', 'cherryBlossoms'],
            }

    def _clean_surrogate_chars(self, text: str) -> str:
        """清理无法编码的Unicode代理字符"""
        # 移除代理对字符
        text = re.sub(r'[\ud800-\udfff]', '', text)
        # 移除其他非UTF-8可编码的字符
        text = text.encode('utf-8', errors='ignore').decode('utf-8')
        return text

    def _read_character_prompts(self, prompt_file_path: str) -> dict:
        """读取角色提示词文件（仅保留核心人设，不强制风格）"""
        if not os.path.isabs(prompt_file_path):
            prompt_file_path = os.path.join(self.character_prompt_root, prompt_file_path)

        try:
            with open(prompt_file_path, "r", encoding="utf-8") as f:
                lines = f.readlines()

            # 解析提示词为字典
            character_info = {}
            for line in lines:
                if ":" in line:
                    key, value = line.split(":", 1)
                    key = key.strip()
                    value = self._clean_surrogate_chars(value.strip())
                    character_info[key] = value

            # 检验必要字段（仅保留核心）
            required_fields = ["角色名称", '角色定位', '说话风格']
            for field in required_fields:
                if field not in character_info:
                    raise ValueError(f"角色提示词缺少必要字段:{field}")

            return character_info
        except FileNotFoundError:
            raise Exception(f"角色提示词文件不存在:{prompt_file_path}")
        except Exception as e:
            raise Exception(f"读取角色提示词失败:{str(e)}")

    def _question_count(self, character_count: int) -> int:
        """按篇幅自适应题量：少于 1500 字 3 道，之后每 1500 字 +1，上限 8 道。"""
        if character_count < 1500:
            return 3
        buckets = 1 + (character_count - 1500) // 1500
        return min(8, 3 + buckets)

    def _good_threshold(self, question_count: int) -> int:
        """好结局阈值：60% 题目正确，每题 20 分。"""
        return ((question_count * 3 + 4) // 5) * 20

    def _build_dynamic_prompt(self, paper_content: dict, character_infos: list, figure_file: str = "") -> str:
        """动态构建提示词：完整视觉小说体验（演出+计分+个性化+结局分支）"""
        # 角色描述
        character_desc = ""
        for idx, char_info in enumerate(character_infos):
            character_desc += f"""
角色{idx + 1}:
- 名称: {char_info['角色名称']}
- 定位: {char_info['角色定位']}
- 说话风格: {char_info['说话风格']}
要求：对话符合角色人设，自然流畅，称呼玩家为"前辈"。
"""

        # 清理论文内容
        paper_title = self._clean_surrogate_chars(paper_content['title'])
        paper_content_clean = self._clean_surrogate_chars(paper_content['content'])
        paper_character_count = len(paper_content_clean)
        paper_abstract = paper_content['abstract']
        # 论文正文过长时截断（保留摘要+前6000字符，避免超出上下文）
        if len(paper_content_clean) > 6000:
            paper_content_clean = paper_content_clean[:6000] + "\n...(内容过长已截断)"

        question_count = self._question_count(paper_character_count)
        good_threshold = self._good_threshold(question_count)

        # 动态加载素材清单，生成资源说明
        manifest = self._load_assets_manifest()
        backgrounds = manifest.get('backgrounds', ['bg.png'])
        bgm_list = manifest.get('bgm', ['s_Title.mp3'])
        effects = manifest.get('effects', ['rain', 'snow', 'cherryBlossoms'])
        figures = manifest.get('figures', [])

        bg_desc = '、'.join(backgrounds)
        bgm_desc = '、'.join(bgm_list)
        effect_desc = '、'.join(effects)

        # 背景主题适配提示（AI根据论文内容选择）
        bg_hint = ""
        if any('bg_classroom' in b for b in backgrounds) or any('bg_bedroom' in b for b in backgrounds):
            bg_hint = """
背景主题适配（根据论文内容选择最合适的背景）：
- 教学类/学术类内容 → bg_classroom.png（教室）
- 生活类/轻松内容 → bg_bedroom.png 或 bg_livingroom.png（卧室/客厅）
- 旅行/地理/户外内容 → bg_road.png（公路）
- 其他 → bg.png（默认）
"""

        if figure_file:
            figure_section = f"""
【可用演出资源（必须使用）】
- 主角立绘: {figure_file} （用 changeFigure:{figure_file} 显示，这是玩家选定的角色）
- 其他立绘: {'、'.join(figures)} （备用，一般不用）
- 背景图: {bg_desc} （用 changeBg:文件名 显示）{bg_hint}
- 背景音乐: {bgm_desc} （用 bgm:文件名 -volume=60 -enter=3000; 播放）
- 天气特效: pixiInit; 后可用 pixiPerform:特效名; （可选：{effect_desc}）
- 立绘动画: setAnimation:enter-from-left/enter-from-right/shake -target=fig-center -next;
"""
        else:
            figure_section = f"""
【可用演出资源（必须使用，无立绘模式）】
- 背景图: {bg_desc} （用 changeBg:文件名 显示）{bg_hint}
- 背景音乐: {bgm_desc} （用 bgm:文件名 -volume=60 -enter=3000; 播放）
- 天气特效: pixiInit; 后可用 pixiPerform:特效名; （可选：{effect_desc}）
"""

        prompt = f"""你是WebGAL视觉小说脚本创作者。请根据论文内容生成一个完整的视觉小说学习游戏脚本。

{figure_section}

【WebGAL脚本语法（必须严格遵守）】
- 对话: 角色名:台词; （英文冒号+英文分号）
- 旁白: :台词; （冒号前留空）
- 黑屏独白: intro:第一行|第二行|第三行 -hold; （|是换行）
- 选择题: choose:选项1:A1|选项2:B1|选项3:C1; （仅3个选项）
- 标签: label:A1; / label:end1; （数字与题号对应）
- 跳转: jumpLabel:end1;
- 设置变量: setVar:score=0; / setVar:score=score+20;
- 用户输入: getUserInput:name -title=请问怎么称呼您 -buttonText=确认;
- 变量插值: {{name}} 在台词中显示玩家名字
- 条件跳转: jumpLabel:good_end -when=score>={good_threshold};
- 结束: end;

【脚本结构（严格按此顺序）】

第一部分-开场演出：
intro:论文主题相关的引入文字|两到三行|营造氛围 -hold;
bgm:s_Title.mp3 -volume=60 -enter=3000;
changeBg:bg.png -next;
{f"setAnimation:enter-from-right -target=fig-center -next;{chr(10)}changeFigure:{figure_file} -next;" if figure_file else ""}
角色名:开场问候（用{{name}}称呼玩家）;

第二部分-询问姓名：
getUserInput:name -title=请问怎么称呼您 -buttonText=确认;
角色名:很高兴认识您，{{name}}！今天我们一起学习《论文主题》;

第三部分-初始化计分：
setVar:score=0;

第四部分-共 {question_count} 道问答题（N从1到{question_count}）：
题目数量：共 {question_count} 道，不要多也不要少；根据论文内容覆盖核心知识点，难度递进。
角色名:自然引出题目（1-2句，贴合角色人设）;
choose:选项A文本:A{{N}}|选项B文本:B{{N}}|选项C文本:C{{N}};
label:A{{N}};
角色名:回应（若错误：解释原因+正确原理，2-3句）;
jumpLabel:end{{N}};
label:B{{N}};
角色名:回应（若正确：setVar:score=score+20; 然后夸奖+讲解，2-3句）;
jumpLabel:end{{N}};
label:C{{N}};
角色名:回应（若错误：解释原因+正确原理，2-3句）;
jumpLabel:end{{N}};
label:end{{N}};
角色名:明确正确答案+核心讲解（2-3句，含实际应用例子）;
（N 为题号，取 1..{question_count}：第 1 题用 A1/B1/C1/end1，第 2 题用 A2/B2/C2/end2，依此类推；禁止所有题目复用同一组标签）
（除最后一题外：角色名:自然过渡到下一题;）

最后部分-结局分支（根据分数）：
角色名:学习结束的总结（1-2句）;
jumpLabel:good_end -when=score>={good_threshold};
jumpLabel:bad_end;

label:good_end;
角色名:高分结局：真诚夸奖{{name}}的表现（3句，有温度的总结）;
jumpLabel:final;

label:bad_end;
角色名:低分结局：温柔鼓励{{name}}不要气馁，强调学到的知识（3句）;
jumpLabel:final;

label:final;
角色名:告别语（1-2句）;
end;

【内容要求】
1. 台词符合角色人设，自然日常，不机械罗列知识点
2. 每句台词20字以内，超长自然拆分
3. 知识点讲解详细有层次：错误原因+正确原理+实际例子
4. 在合适位置插入演出：如讲到环境相关内容时用天气特效、答对时立绘shake动画
5. 只输出脚本内容，无任何解释、标题、代码块标记

【论文内容】
论文标题：{paper_title}
论文摘要：{paper_abstract}
论文内容：{paper_content_clean}

【角色设定】
{character_desc}
"""
        return self._clean_surrogate_chars(prompt.strip())

    def _format_validate_and_fix(self, script_text: str) -> str:
        """格式修复（仅保留格式兜底，移除所有风格强制修复）"""
        lines = script_text.strip().split('\n')
        fixed_lines = []

        for line in lines:
            line = self._clean_surrogate_chars(line).strip()
            if not line:
                continue

            # 修复1：jumpLabel行多余数字
            if line.startswith('jumpLabel:'):
                match = re.match(r'(jumpLabel:end\d+);.*', line)
                if match:
                    line = match.group(1) + ';'
                line = re.sub(r';+', ';', line)
                fixed_lines.append(line)
                continue

            # 修复2：选择题选项数量（移除D选项）
            if line.startswith('choose:'):
                parts = line.split('|')
                if len(parts) > 3:
                    parts = parts[:3]
                    line = '|'.join(parts)
                    if not line.endswith(';'):
                        line += ';'
                line = re.sub(r':D\d+;', ';', line)
                fixed_lines.append(line)
                continue

            # 修复3：行尾多余分号/字符
            if line.endswith(';'):
                line = re.sub(r';+', ';', line)
            else:
                line += ';'

            # 修复4：专业知识错误修正（仅修正事实错误，不修改话术）
            if '数据链路层的数据单元' in line and '正确答案是A' in line:
                line = line.replace('正确答案是A', '正确答案是C')
            if '网络层的数据单元' in line and '正确答案是A' in line:
                line = line.replace('正确答案是A', '正确答案是C')

            # 移除所有强制添加口头禅的逻辑，保留对话自然性
            fixed_lines.append(line)

        # 最终清理：只移除连续重复行，保留不同分支中相同的加分/跳转
        final_lines = []
        for line in fixed_lines:
            if line.strip() and (not final_lines or final_lines[-1] != line):
                final_lines.append(line)

        return '\n'.join(final_lines)

    def _process_character_prompt(self,raw_prompt_path: str)-> str:
        """调用AI加工角色提示词，按指定格式优化"""
        try:
            with open(raw_prompt_path, 'r', encoding='utf-8') as f:
                raw_prompt = f.read()

            process_prompt = f"""
            请将以下原始角色提示词加工为指定格式，要求：
            1. 严格按照以下格式输出，仅输出加工后的内容，无多余字符：
            角色名称: [名称]
            角色定位: [详细定位，包含年龄、身份、性格、核心目标]
            说话风格: [详细风格描述，包含称呼、语速、语气、句式、语气词等]
            常用语气词: [列举常用语气词，用、分隔]
            2. 加工后的内容要贴合人设，语言流畅，符合GAL游戏角色设定风格；
            3. 保留原始提示词的核心信息，优化表述，补充合理的细节（如年龄、身份背景）。
    
            原始提示词：
            {raw_prompt}
            """

            response = self.client.chat.completions.create(
                model=self.model_name,
                messages=[
                    {"role": "system", "content": "你是专业的GAL游戏角色设定师，擅长优化角色提示词格式和内容。"},
                    {"role": "user", "content": process_prompt}
                ],
                temperature=0.3,
                max_tokens=1000
            )

            processed_prompt = response.choices[0].message.content.strip()

            with open(raw_prompt_path,'w',encoding='utf-8') as f:
                f.write(processed_prompt)

            return processed_prompt
        except Exception as e:
            raise Exception(f"加工角色提示词失败:{str(e)}")

    def generate_script(self, paper_path: str, character_prompt_files: list, figure_file: str = "") -> str:
        """
        生成完整视觉小说体验的GAL脚本
        :param paper_path: 论文路径
        :param character_prompt_files: 角色提示词文件路径列表
        :param figure_file: 角色立绘文件名（WebGAL figure目录内，空则无立绘）
        :return: 符合要求的脚本字符串
        """
        # 前置校验：API密钥是否配置
        if not self.client:
            raise Exception("未配置AI API密钥，请在系统设置中配置，或在.env文件添加DEEPSEEK_API_KEY;")

        # 解析论文
        parser = PaperParser(paper_path)
        paper_content = parser.parse()

        # 读取并加工所有角色的提示词
        character_infos = []
        for prompt_file in character_prompt_files:
            self._process_character_prompt(prompt_file)
            char_info = self._read_character_prompts(prompt_file)
            character_infos.append(char_info)

        if not character_infos:
            raise Exception("未选择任何角色，请至少选择一个角色;")

        # 构建动态prompt（含立绘/演出资源信息）
        prompt = self._build_dynamic_prompt(paper_content, character_infos, figure_file)

        try:
            response = self.client.chat.completions.create(
                model=self.model_name,
                messages=[
                    {"role": "system",
                     "content": "你是专业的WebGAL视觉小说脚本创作者，精通WebGAL脚本语法（对话/选择/变量/条件跳转/立绘/背景/BGM/动画/特效），能生成演出丰富、对话自然、知识点讲解详细的完整视觉小说学习游戏脚本。"},
                    {"role": "user", "content": prompt}
                ],
                temperature=0.5,
                max_tokens=8192,
                top_p=0.95,
                stream=False
            )

            # 解析并处理脚本
            script_text = response.choices[0].message.content
            script_text = self._clean_surrogate_chars(script_text)
            script_text = script_text.replace('```', '').strip()

            # 格式修复
            final_script = self._format_validate_and_fix(script_text)

            # 后处理：确保关键结构存在（兜底）
            final_script = self._ensure_essential_structure(final_script)

            return final_script

        except Exception as e:
            if "AuthenticationError" in str(e):
                raise Exception(f"AI API密钥错误：{str(e)}，请检查系统设置或.env文件;")
            elif "RateLimitError" in str(e):
                raise Exception(f"AI API调用频率超限：{str(e)}，请稍后重试;")
            else:
                raise Exception(f"生成脚本失败:{str(e)};")

    def _ensure_essential_structure(self, script: str) -> str:
        """兜底校验：确保脚本有关键结构，缺失则补全"""
        lines = script.strip().split('\n')
        # 必须有 end; 结尾
        non_empty = [l for l in lines if l.strip()]
        if non_empty and not non_empty[-1].strip().startswith('end'):
            script += '\nend;'
        # 必须有计分变量（视觉小说的核心机制）
        if 'setVar:score' not in script:
            # 在第一个对话前插入
            for i, line in enumerate(lines):
                if ':' in line and not line.strip().startswith(('intro', 'bgm', 'changeBg', 'changeFigure', 'setAnimation', 'pixi', 'getUserInput', 'setVar', 'choose', 'label', 'jumpLabel', 'end')):
                    lines.insert(i, 'setVar:score=0;')
                    break
            script = '\n'.join(lines)
        return script


# 测试代码
if __name__ == '__main__':
    import sys

    if len(sys.argv) < 3:
        print("用法：python gal_script_generator.py <论文路径> <角色提示词文件> [立绘文件名]")
        sys.exit(1)

    test_paper_path = sys.argv[1]
    test_character_files = [sys.argv[2]]  # 角色提示词文件（如nene.txt）
    test_figure = sys.argv[3] if len(sys.argv) > 3 else ""  # 立绘文件名（可选）

    generator = GalScriptGenerator()
    try:
        script = generator.generate_script(test_paper_path, test_character_files, test_figure)
        # 直接输出脚本内容（供Java读取）
        print(script)
    except Exception as e:
        print(f"生成失败:{str(e)}", file=sys.stderr)
        sys.exit(1)