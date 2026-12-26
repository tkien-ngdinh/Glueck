import os

# Cấu hình tên file xuất ra và các thư mục/file cần bỏ qua
OUTPUT_FILE = "merged_project.txt"
IGNORE_DIRS = {'.git', '.gradle', '.idea', 'build', 'node_modules', '__pycache__', 'venv'}
IGNORE_EXTS = {'.png', '.jpg', '.jpeg', '.gif', '.ico', '.pdf', '.zip', '.jar', '.apk', '.class', '.DS_Store'}

def generate_tree(startpath):
    lines = ["=== CẤU TRÚC THƯ MỤC DỰ ÁN ===\n"]
    for root, dirs, files in os.walk(startpath):
        # Lọc bỏ thư mục rác
        dirs[:] = sorted([d for d in dirs if d not in IGNORE_DIRS])
        level = root.replace(startpath, '').count(os.sep)
        indent = '    ' * level
        folder_name = os.path.basename(root) if os.path.basename(root) != '.' else 'ROOT'
        lines.append(f"{indent}├── {folder_name}/")
        
        subindent = '    ' * (level + 1)
        for f in sorted(files):
            if f in {OUTPUT_FILE, 'merge_code.py'} or any(f.endswith(ext) for ext in IGNORE_EXTS):
                continue
            lines.append(f"{subindent}└── {f}")
    return "\n".join(lines) + "\n\n"

def merge_files(startpath):
    tree_content = generate_tree(startpath)
    
    with open(OUTPUT_FILE, 'w', encoding='utf-8') as outfile:
        outfile.write(tree_content)
        outfile.write("=" * 60 + "\n")
        outfile.write("=== CHI TIẾT NỘI DUNG TỪNG FILE ===\n")
        outfile.write("=" * 60 + "\n\n")
        
        for root, dirs, files in os.walk(startpath):
            dirs[:] = sorted([d for d in dirs if d not in IGNORE_DIRS])
            for f in sorted(files):
                if f in {OUTPUT_FILE, 'merge_code.py'} or any(f.endswith(ext) for ext in IGNORE_EXTS):
                    continue
                
                filepath = os.path.join(root, f)
                rel_path = os.path.relpath(filepath, startpath)
                
                # Ghi phần tiêu đề và phân cách file
                outfile.write(f"\n{'=' * 60}\n")
                outfile.write(f"FILE: {rel_path}\n")
                outfile.write(f"{'=' * 60}\n\n")
                
                # Đọc và ghi nội dung file
                try:
                    with open(filepath, 'r', encoding='utf-8') as infile:
                        outfile.write(infile.read())
                        outfile.write("\n")
                except UnicodeDecodeError:
                    outfile.write("[Không thể đọc nội dung: File nhị phân hoặc sai bảng mã]\n")

    print(f"✅ Đã gộp xong toàn bộ source code vào file: {OUTPUT_FILE}")

if __name__ == "__main__":
    merge_files(".")