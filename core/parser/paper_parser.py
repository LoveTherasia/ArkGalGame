import os
import PyPDF2
from docx import Document
from dotenv import load_dotenv

class PaperParser:
    def __init__(self, file_path: str):
        self.file_path = file_path
        self.file_type = self.get_file_type()
        self.parsed_content = {}

    def get_file_type(self) -> str:
        """判断文件类型"""
        if self.file_path.endswith('.pdf'):
            return 'pdf'
        elif self.file_path.endswith('.docx'):
            return 'docx'
        elif self.file_path.endswith('.txt'):
            return 'txt'
        else:
            raise ValueError('仅支持PDF、Word和TXT格式')

    def parse_pdf(self) -> dict:
        """解析PDF文件"""
        try:
            with open(self.file_path, 'rb') as f:
                reader = PyPDF2.PdfReader(f)
                # 提取文本
                full_text = ''
                for page in reader.pages:
                    page_text = page.extract_text()
                    if page_text:
                        full_text += page_text + '\n'
                # 简单结构化
                self.parsed_content = {
                    'title': full_text.split('\n')[0].strip() if full_text else '未知标题',
                    'abstract': self._extract_abstract(full_text),
                    'content': full_text,
                    'page_count': len(reader.pages)
                }
                return self.parsed_content
        except Exception as e:
            raise RuntimeError(f"解析PDF文件失败: {e}")

    def parse_docx(self) -> dict:
        """解析word文档"""
        try:
            doc = Document(self.file_path)
            full_text = '\n'.join([para.text for para in doc.paragraphs])

            self.parsed_content = {
                'title': doc.core_properties.title or full_text.split('\n')[0].strip(),
                'abstract': self._extract_abstract(full_text),
                'content': full_text,
                'page_count': max(1, len(doc.paragraphs) // 20)
            }
            return self.parsed_content
        except Exception as e:
            raise RuntimeError(f"解析Word文件失败: {e}")

    def parse_txt(self) -> dict:
        """解析纯文本文件"""
        try:
            with open(self.file_path, 'r', encoding='utf-8', errors='replace') as f:
                full_text = f.read()
            self.parsed_content = {
                'title': full_text.split('\n')[0].strip() if full_text else '未知标题',
                'abstract': self._extract_abstract(full_text),
                'content': full_text,
                'page_count': max(1, full_text.count('\n') // 40)
            }
            return self.parsed_content
        except Exception as e:
            raise RuntimeError(f"解析TXT文件失败: {e}")

    def _extract_abstract(self, full_text: str) -> str:
        """提取摘要（修复：原实现return在循环内导致提前返回）"""
        if not full_text:
            return '未找到摘要'
        abstract_keywords = ['摘要', 'Abstract', "ABSTRACT"]
        for keyword in abstract_keywords:
            if keyword in full_text:
                abstract_start = full_text.index(keyword) + len(keyword)
                # 截取到下一个章节关键词
                end_keywords = ['引言', 'Introduction', 'INTRODUCTION', '关键词', 'Keywords']
                abstract_end = min(
                    (full_text[abstract_start:].index(ek) for ek in end_keywords if ek in full_text[abstract_start:]),
                    default=len(full_text)
                )
                result = full_text[abstract_start:abstract_start + abstract_end].strip()
                if result:
                    return result[:500]  # 限制长度，避免prompt过长
        return '未找到摘要'

    def parse(self):
        """统一解析入口"""
        if self.file_type == 'pdf':
            return self.parse_pdf()
        elif self.file_type == 'docx':
            return self.parse_docx()
        elif self.file_type == 'txt':
            return self.parse_txt()
