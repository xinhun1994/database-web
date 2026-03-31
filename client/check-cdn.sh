#!/bin/bash
# 检查前端代码中是否有访问公网/CDN的情况

echo "=== 检查前端代码中的 CDN 和公网访问 ==="
echo ""

# 检查源代码中的 HTTP/HTTPS URL
echo "1. 检查源代码中的 HTTP/HTTPS URL:"
grep -r "https://\|http://" src/ --include="*.ts" --include="*.tsx" --include="*.js" --include="*.jsx" 2>/dev/null | grep -v "// " | grep -v "console.log" | grep -v "console.error" | grep -v "console.warn" | grep -v "LICENSE" | grep -v "Copyright" | head -20

echo ""
echo "2. 检查是否有 CDN 相关关键词:"
grep -r "cdn\|CDN\|jsdelivr\|unpkg\|cloudflare" src/ --include="*.ts" --include="*.tsx" --include="*.js" --include="*.jsx" -i 2>/dev/null | head -20

echo ""
echo "3. 检查 HTML 文件:"
grep -r "https://\|http://\|cdn\|CDN" public/ --include="*.html" -i 2>/dev/null

echo ""
echo "4. 检查是否有动态创建 script/link 标签:"
grep -r "createElement.*script\|createElement.*link\|document.write" src/ --include="*.ts" --include="*.tsx" --include="*.js" --include="*.jsx" -i 2>/dev/null

echo ""
echo "5. 检查 API 调用是否都是相对路径:"
grep -r "api\.get\|api\.post\|axios\.get\|axios\.post\|fetch\(" src/ --include="*.ts" --include="*.tsx" --include="*.js" --include="*.jsx" 2>/dev/null | grep -E "https://|http://" | head -10

echo ""
echo "=== 检查完成 ==="

