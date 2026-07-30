import './style.css'
import * as echarts from 'echarts'
import 'echarts-gl'

function appendLog(message: string, level: 'info' | 'error' | 'success' | 'warning' = 'info') {
  const container = document.getElementById('log-container')
  if (!container) return

  const line = document.createElement('div')
  line.className = `log-line ${level}`

  // 时间戳
  const timeSpan = document.createElement('span')
  timeSpan.className = 'time'
  const now = new Date()
  timeSpan.textContent = now.toLocaleTimeString('zh-CN', { hour12: false })

  // 日志等级标签
  const levelSpan = document.createElement('span')
  levelSpan.className = 'log-level'
  levelSpan.textContent = level.toUpperCase()

  // 日志内容
  const contentSpan = document.createElement('span')
  contentSpan.className = 'log-content'
  contentSpan.textContent = message

  line.appendChild(timeSpan)
  line.appendChild(levelSpan)
  line.appendChild(contentSpan)

  container.appendChild(line)

  // 平滑滚动到底部
  container.scrollTo({
    top: container.scrollHeight,
    behavior: 'smooth'
  })

  // 限制日志数量，保持最新100条
  const logs = container.querySelectorAll('.log-line')
  if (logs.length > 100) {
    logs[0].remove()
  }
}

function setupTabs() {
  const navItems = document.querySelectorAll<HTMLButtonElement>('.nav-item')
  const contents = document.querySelectorAll<HTMLElement>('.tab-content')
  const pageTitle = document.getElementById('page-title')
  const pageSubtitle = document.getElementById('page-subtitle')
  let chartsInitialized = false

  // 标签页标题配置
  const tabTitles: Record<string, { title: string; subtitle: string }> = {
    dashboard: {
      title: '数据采集中心',
      subtitle: '配置并执行 Lemmy 数据采集任务'
    },
    visualization: {
      title: '数据可视化中心',
      subtitle: '实时监控 Lemmy 社区数据'
    },
    query: {
      title: '数据查询中心',
      subtitle: '查询和浏览采集的数据'
    },
    logs: {
      title: '系统日志中心',
      subtitle: '查看系统运行日志和操作记录'
    }
  }

  // 更新页面标题（带动画效果）
  function updatePageTitle(tab: string) {
    const config = tabTitles[tab]
    if (config && pageTitle && pageSubtitle) {
      // 淡出效果
      pageTitle.style.opacity = '0'
      pageSubtitle.style.opacity = '0'
      pageTitle.style.transform = 'translateY(-5px)'
      pageSubtitle.style.transform = 'translateY(-5px)'

      // 延迟更新文本并淡入
      setTimeout(() => {
        pageTitle.textContent = config.title
        pageSubtitle.textContent = config.subtitle

        // 淡入效果
        setTimeout(() => {
          pageTitle.style.opacity = '1'
          pageSubtitle.style.opacity = '1'
          pageTitle.style.transform = 'translateY(0)'
          pageSubtitle.style.transform = 'translateY(0)'
        }, 50)
      }, 150)
    }
  }

  navItems.forEach((item) => {
    item.addEventListener('click', () => {
      const target = item.dataset.tab
      if (!target) return

      navItems.forEach((t) => t.classList.toggle('active', t === item))
      contents.forEach((c) =>
        c.classList.toggle('active', c.dataset.content === target)
      )

      // 更新页面标题
      updatePageTitle(target)

      // 切换到数据可视化标签页时初始化图表
      if (target === 'visualization' && !chartsInitialized) {
        chartsInitialized = true
        setTimeout(async () => {
          await initPostsPerDayChart()
          await initCommunityRankingChart()
          await initPostScoreDistributionChart()

          // 增加延迟，确保 DOM 完全渲染
          setTimeout(async () => {
            await initCommunityActivityChart()
            await initTopAuthorsChart()
            await initContentTypeChart()
            await initPostingTimeHeatmap()
            await initCommunitySizeChart()
            await initPostQualityChart()
            await initCommunity3DChart()
          }, 200)
        }, 100)
      }
    })
  })
}

function updateBackendStatus(online: boolean) {
  const statusDot = document.getElementById('backend-status')
  const statusText = document.querySelector('.status-text')
  if (statusDot && statusText) {
    if (online) {
      statusDot.classList.add('online')
      statusDot.classList.remove('offline')
      statusText.textContent = '后端已连接'
    } else {
      statusDot.classList.add('offline')
      statusDot.classList.remove('online')
      statusText.textContent = '后端未连接'
    }
  }
}

// 数字动画效果
function animateNumber(el: HTMLElement, targetValue: number, duration: number = 600) {
  const startValue = 0
  const startTime = performance.now()

  // 移除空状态样式
  el.classList.remove('empty')
  el.classList.add('counting')

  function update(currentTime: number) {
    const elapsed = currentTime - startTime
    const progress = Math.min(elapsed / duration, 1)

    // 使用 easeOutExpo 缓动函数
    const easeProgress = 1 - Math.pow(1 - progress, 3)
    const currentValue = Math.round(startValue + (targetValue - startValue) * easeProgress)

    el.textContent = currentValue.toLocaleString()

    if (progress < 1) {
      requestAnimationFrame(update)
    } else {
      el.classList.remove('counting')
    }
  }

  requestAnimationFrame(update)
}

// 设置空状态
function setEmptyState(el: HTMLElement, text: string = '暂无数据') {
  el.classList.add('empty')
  el.textContent = text
}

async function fetchDbStats(silent = false) {
  const dbCommunitiesEl = document.getElementById('db-communities')
  const dbPostsEl = document.getElementById('db-posts')
  const dbAvgPostsEl = document.getElementById('db-avg-posts')
  const dbTotalScoreEl = document.getElementById('db-total-score')

  if (!silent) {
    if (dbCommunitiesEl) { dbCommunitiesEl.classList.remove('empty'); dbCommunitiesEl.textContent = '...' }
    if (dbPostsEl) { dbPostsEl.classList.remove('empty'); dbPostsEl.textContent = '...' }
    if (dbAvgPostsEl) { dbAvgPostsEl.classList.remove('empty'); dbAvgPostsEl.textContent = '...' }
    if (dbTotalScoreEl) { dbTotalScoreEl.classList.remove('empty'); dbTotalScoreEl.textContent = '...' }
    appendLog('正在向后端请求数据库统计信息。', 'info')
  }

  try {
    const resp = await fetch('http://localhost:9000/api/admin/db-stats')
    if (resp.ok) {
      const data = await resp.json()

      // 使用数字动画效果
      if (dbCommunitiesEl) animateNumber(dbCommunitiesEl, data.communities)
      if (dbPostsEl) animateNumber(dbPostsEl, data.posts)

      // 计算平均帖子数
      const avgPosts = data.communities > 0 ? Math.round(data.posts / data.communities) : 0
      if (dbAvgPostsEl) animateNumber(dbAvgPostsEl, avgPosts)

      // 获取总点赞数（需要额外请求）
      try {
        const postsResp = await fetch('http://localhost:9000/api/stats/query-posts?limit=9999')
        if (postsResp.ok) {
          const postsData = await postsResp.json()
          const totalScore = postsData.posts.reduce((sum: number, post: any) => sum + post.score, 0)
          if (dbTotalScoreEl) animateNumber(dbTotalScoreEl, totalScore)
        } else {
          if (dbTotalScoreEl) setEmptyState(dbTotalScoreEl, '无数据')
        }
      } catch {
        if (dbTotalScoreEl) setEmptyState(dbTotalScoreEl, '无数据')
      }

      updateBackendStatus(true)
      if (!silent) {
        appendLog(`数据库统计：社区数=${data.communities}，帖子数=${data.posts}，平均${avgPosts}帖/社区。`, 'info')
      }
      return data
    } else {
      if (dbCommunitiesEl) setEmptyState(dbCommunitiesEl, '加载失败')
      if (dbPostsEl) setEmptyState(dbPostsEl, '加载失败')
      if (dbAvgPostsEl) setEmptyState(dbAvgPostsEl, '加载失败')
      if (dbTotalScoreEl) setEmptyState(dbTotalScoreEl, '加载失败')
      updateBackendStatus(false)
      if (!silent) {
        appendLog(`统计请求失败，HTTP 状态码 ${resp.status}。`, 'error')
      }
      return null
    }
  } catch (e) {
    console.error(e)
    if (dbCommunitiesEl) setEmptyState(dbCommunitiesEl, '连接失败')
    if (dbPostsEl) setEmptyState(dbPostsEl, '连接失败')
    if (dbAvgPostsEl) setEmptyState(dbAvgPostsEl, '连接失败')
    if (dbTotalScoreEl) setEmptyState(dbTotalScoreEl, '连接失败')
    updateBackendStatus(false)
    if (!silent) {
      appendLog('统计请求失败，请确保后端服务已启动（http://localhost:9000）。', 'error')
    }
    return null
  }
}

function updateEstimate() {
  const communityPagesInput = document.getElementById('input-community-pages') as HTMLInputElement
  const postPagesInput = document.getElementById('input-post-pages') as HTMLInputElement
  const estimateCommunitiesEl = document.getElementById('estimate-communities')
  const estimatePostsEl = document.getElementById('estimate-posts')

  if (communityPagesInput && postPagesInput && estimateCommunitiesEl && estimatePostsEl) {
    const communityPages = parseInt(communityPagesInput.value) || 2
    const postPages = parseInt(postPagesInput.value) || 2
    const communities = communityPages * 20
    const posts = communities * postPages * 20

    estimateCommunitiesEl.textContent = communities.toString()
    estimatePostsEl.textContent = posts.toString()
  }
}

async function setupControlPanel() {
  const btnCollect = document.getElementById('btn-collect') as HTMLButtonElement | null
  const collectStatusEl = document.getElementById('collect-status') as HTMLDivElement | null
  const btnDbStats = document.getElementById('btn-db-stats') as HTMLButtonElement | null
  const btnClear = document.getElementById('btn-clear-data') as HTMLButtonElement | null
  const clearStatusEl = document.getElementById('clear-status') as HTMLParagraphElement | null
  const btnClearLogs = document.getElementById('btn-clear-logs') as HTMLButtonElement | null
  const btnHelp = document.getElementById('btn-help') as HTMLButtonElement | null
  const communityPagesInput = document.getElementById('input-community-pages') as HTMLInputElement
  const postPagesInput = document.getElementById('input-post-pages') as HTMLInputElement

  // 页面加载时自动查询数据库统计
  await fetchDbStats(true)

  // 监听输入框变化，更新预估
  if (communityPagesInput) {
    communityPagesInput.addEventListener('input', updateEstimate)
  }
  if (postPagesInput) {
    postPagesInput.addEventListener('input', updateEstimate)
  }

  // 帮助按钮
  if (btnHelp) {
    btnHelp.addEventListener('click', () => {
      window.open('/user-guide.html', '_blank')
    })
  }

  // 清空日志
  if (btnClearLogs) {
    btnClearLogs.addEventListener('click', () => {
      const container = document.getElementById('log-container')
      if (container) {
        container.innerHTML = ''
        appendLog('日志已清空', 'success')
      }
    })
  }

  if (btnCollect && collectStatusEl && communityPagesInput && postPagesInput) {
    btnCollect.addEventListener('click', async () => {
      btnCollect.disabled = true
      const communityPages = parseInt(communityPagesInput.value) || 2
      const postPages = parseInt(postPagesInput.value) || 2

      // 禁用输入框
      communityPagesInput.disabled = true
      postPagesInput.disabled = true

      const statusSpan = collectStatusEl.querySelector('span')
      if (statusSpan) {
        statusSpan.innerHTML = '<span style="color: var(--primary-6)">正在采集数据，请稍候...</span>'
      }
      appendLog(`开始采集：社区页数=${communityPages}，帖子页数=${postPages}`, 'info')

      // 先获取当前数据库数量
      let beforeCommunities = 0
      let beforePosts = 0
      try {
        const statsResp = await fetch('http://localhost:9000/api/admin/db-stats')
        if (statsResp.ok) {
          const stats = await statsResp.json()
          beforeCommunities = stats.communities || 0
          beforePosts = stats.posts || 0
        }
      } catch (e) {
        console.warn('获取初始统计失败', e)
      }

      try {
        // 发送采集请求（后端立即返回）
        const resp = await fetch(`http://localhost:9000/api/collect/run-once?communityPages=${communityPages}&postPages=${postPages}`, {
          method: 'POST',
        })

        if (resp.ok) {
          appendLog('采集任务已启动，正在后台执行...', 'info')

          // 轮询检查采集进度
          let pollCount = 0
          const maxPolls = 60 // 最多轮询60次（2分钟）
          const pollInterval = setInterval(async () => {
            pollCount++
            try {
              const statsResp = await fetch('http://localhost:9000/api/admin/db-stats')
              if (statsResp.ok) {
                const stats = await statsResp.json()
                const newCommunities = (stats.communities || 0) - beforeCommunities
                const newPosts = (stats.posts || 0) - beforePosts

                if (statusSpan) {
                  statusSpan.innerHTML = `<span style="color: var(--primary-6)">采集中...</span>`
                }

                // 如果数据有变化且连续2次没有新增，认为采集完成
                if (newPosts > 0 || newCommunities > 0) {
                  // 等待稳定后结束
                  setTimeout(() => {
                    clearInterval(pollInterval)
                    if (statusSpan) {
                      statusSpan.innerHTML = `<span style="color: var(--success-6)">✓ 采集完成</span>`
                    }
                    appendLog('采集完成', 'success')
                    fetchDbStats(false)
                    btnCollect.disabled = false
                    communityPagesInput.disabled = false
                    postPagesInput.disabled = false
                  }, 5000)
                  clearInterval(pollInterval)
                }
              }
            } catch (e) {
              console.warn('轮询统计失败', e)
            }

            // 超时处理
            if (pollCount >= maxPolls) {
              clearInterval(pollInterval)
              if (statusSpan) {
                statusSpan.innerHTML = '<span style="color: var(--warning-6)">⚠ 采集可能仍在进行，请手动刷新统计</span>'
              }
              appendLog('轮询超时，采集可能仍在后台进行，请稍后手动刷新统计', 'warning')
              btnCollect.disabled = false
              communityPagesInput.disabled = false
              postPagesInput.disabled = false
            }
          }, 2000) // 每2秒检查一次
        } else {
          const errorBody = await resp.text()
          if (statusSpan) {
            statusSpan.innerHTML = `<span style="color: var(--error-6)">✗ 采集失败：HTTP ${resp.status}</span>`
          }
          appendLog(`采集失败，HTTP 状态码 ${resp.status}，错误：${errorBody}`, 'error')
          btnCollect.disabled = false
          communityPagesInput.disabled = false
          postPagesInput.disabled = false
        }
      } catch (e) {
        console.error('采集请求异常:', e)
        if (statusSpan) {
          statusSpan.innerHTML = '<span style="color: var(--error-6)">✗ 网络错误，请确保后端服务已启动</span>'
        }
        appendLog('采集请求失败，请确保后端服务已启动', 'error')
        btnCollect.disabled = false
        communityPagesInput.disabled = false
        postPagesInput.disabled = false
      }
    })
  }

  if (btnDbStats) {
    btnDbStats.addEventListener('click', async () => {
      btnDbStats.disabled = true
      await fetchDbStats(false)
      btnDbStats.disabled = false
    })
  }

  if (btnClear && clearStatusEl) {
    btnClear.addEventListener('click', async () => {
      if (
        !confirm(
          '确定要清空所有采集数据（community 和 post）吗？此操作不可恢复。'
        )
      ) {
        return
      }
      btnClear.disabled = true
      clearStatusEl.textContent = '正在清空数据，请稍候……'
      appendLog('正在向后端发送清空数据请求。', 'info')
      try {
        const resp = await fetch('http://localhost:9000/api/admin/clear-data', {
          method: 'POST',
        })
        if (resp.ok) {
          const text = await resp.text()
          clearStatusEl.textContent = `已清空数据：${text}`
          appendLog(`数据清空成功，后端响应：${text}`, 'success')
        } else {
          clearStatusEl.textContent = `清空失败：HTTP ${resp.status}`
          appendLog(`清空请求失败，HTTP 状态码 ${resp.status}。`, 'error')
        }
      } catch (e) {
        console.error(e)
        clearStatusEl.textContent = '清空请求失败，请确保后端服务已启动（http://localhost:9000）'
        appendLog('清空请求失败，可能是后端未启动或被浏览器拦截。', 'error')
      } finally {
        btnClear.disabled = false
      }
    })
  }
}

// 设置图表刷新按钮
function setupChartRefresh() {
  const btnRefresh = document.getElementById('btn-refresh-chart')
  if (btnRefresh) {
    btnRefresh.addEventListener('click', async () => {
      btnRefresh.setAttribute('disabled', 'true')
      await initPostsPerDayChart()
      await initCommunityRankingChart()
      await initPostScoreDistributionChart()
      await initCommunityActivityChart()
      await initTopAuthorsChart()
      await initContentTypeChart()
      await initPostingTimeHeatmap()
      await initCommunitySizeChart()
      await initPostQualityChart()
      await initCommunity3DChart()
      btnRefresh.removeAttribute('disabled')
      appendLog('所有图表已刷新', 'success')
    })
  }
}

// 每日发帖量趋势图
async function initPostsPerDayChart() {
  const chartEl = document.getElementById('posts-per-day-chart')
  if (!chartEl) return

  try {
    const resp = await fetch('http://localhost:9000/api/stats/posts-per-day?days=30')
    if (!resp.ok) {
      console.error('获取发帖量数据失败', resp.status)
      appendLog(`获取发帖量数据失败: HTTP ${resp.status}`, 'error')
      return
    }

    const data = await resp.json()
    console.log('发帖量数据:', data)

    if (!data.points || data.points.length === 0) {
      console.warn('没有发帖量数据')
      appendLog('没有发帖量数据，请先进行数据采集', 'error')
      return
    }

    const chart = echarts.init(chartEl)

    chart.setOption({
      tooltip: {
        trigger: 'axis',
        formatter: '{b}<br/>发帖数: {c}',
        backgroundColor: 'rgba(0, 0, 0, 0.8)',
        borderColor: '#1677ff',
        borderWidth: 1,
        textStyle: {
          color: '#fff'
        }
      },
      xAxis: {
        type: 'category',
        data: data.points.map((p: any) => p.date),
        axisLabel: {
          rotate: 45,
          fontSize: 12
        },
        axisLine: {
          lineStyle: {
            color: '#d9d9d9'
          }
        }
      },
      yAxis: {
        type: 'value',
        name: '帖子数量',
        nameTextStyle: {
          fontSize: 12,
          color: '#666'
        },
        axisLine: {
          show: true,
          lineStyle: {
            color: '#d9d9d9'
          }
        },
        splitLine: {
          lineStyle: {
            color: '#f0f0f0'
          }
        }
      },
      series: [{
        data: data.points.map((p: any) => p.count),
        type: 'line',
        smooth: true,
        symbol: 'circle',
        symbolSize: 6,
        areaStyle: {
          color: {
            type: 'linear',
            x: 0,
            y: 0,
            x2: 0,
            y2: 1,
            colorStops: [{
              offset: 0,
              color: 'rgba(22, 119, 255, 0.4)'
            }, {
              offset: 1,
              color: 'rgba(22, 119, 255, 0.05)'
            }]
          }
        },
        itemStyle: {
          color: '#1677ff',
          borderWidth: 2,
          borderColor: '#fff'
        },
        lineStyle: {
          width: 3,
          color: '#1677ff'
        }
      }],
      grid: {
        left: '50px',
        right: '30px',
        bottom: '80px',
        top: '30px',
        containLabel: false
      }
    })
  } catch (e) {
    console.error('初始化发帖量图表失败:', e)
  }
}

// 社区帖子数量排行
async function initCommunityRankingChart() {
  const chartEl = document.getElementById('community-ranking-chart')
  if (!chartEl) return

  try {
    // 调用后端API获取社区统计数据
    const resp = await fetch('http://localhost:9000/api/stats/community-ranking?limit=10')
    if (!resp.ok) {
      const errorText = await resp.text()
      console.error('获取社区排行数据失败', resp.status, errorText)
      appendLog(`获取社区排行数据失败: HTTP ${resp.status} - ${errorText}`, 'error')
      // 显示错误提示
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">数据加载失败，请检查后端服务</div>'
      return
    }

    const data = await resp.json()
    console.log('社区排行数据:', data)

    if (!data.communities || data.communities.length === 0) {
      console.warn('没有社区数据')
      appendLog('没有社区数据，请先进行数据采集', 'error')
      // 显示空数据提示
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">暂无数据，请先进行数据采集</div>'
      return
    }

    const chart = echarts.init(chartEl)

    chart.setOption({
      tooltip: {
        trigger: 'axis',
        axisPointer: {
          type: 'shadow'
        },
        formatter: '{b}<br/>帖子数: {c}',
        backgroundColor: 'rgba(0, 0, 0, 0.8)',
        borderColor: '#1677ff',
        borderWidth: 1,
        textStyle: {
          color: '#fff'
        }
      },
      xAxis: {
        type: 'value',
        name: '帖子数量',
        nameTextStyle: {
          fontSize: 12,
          color: '#666'
        },
        axisLine: {
          show: true,
          lineStyle: {
            color: '#d9d9d9'
          }
        },
        splitLine: {
          lineStyle: {
            color: '#f0f0f0'
          }
        }
      },
      yAxis: {
        type: 'category',
        data: data.communities.map((c: any) => c.name),
        axisLabel: {
          interval: 0,
          fontSize: 12,
          formatter: function(value: string) {
            return value.length > 20 ? value.substring(0, 20) + '...' : value
          }
        },
        axisLine: {
          lineStyle: {
            color: '#d9d9d9'
          }
        }
      },
      series: [{
        data: data.communities.map((c: any) => c.postCount),
        type: 'bar',
        barWidth: '60%',
        itemStyle: {
          color: {
            type: 'linear',
            x: 0,
            y: 0,
            x2: 1,
            y2: 0,
            colorStops: [{
              offset: 0,
              color: '#4096ff'
            }, {
              offset: 1,
              color: '#1677ff'
            }]
          },
          borderRadius: [0, 4, 4, 0]
        },
        label: {
          show: true,
          position: 'right',
          fontSize: 12,
          color: '#666'
        }
      }],
      grid: {
        left: '180px',
        right: '80px',
        bottom: '30px',
        top: '30px',
        containLabel: false
      }
    })
  } catch (e) {
    console.error('初始化社区排行图表失败:', e)
  }
}

// 帖子热度分布
async function initPostScoreDistributionChart() {
  const chartEl = document.getElementById('post-score-distribution-chart')
  if (!chartEl) return

  try {
    const resp = await fetch('http://localhost:9000/api/stats/post-score-distribution')
    if (!resp.ok) {
      const errorText = await resp.text()
      console.error('获取帖子热度分布数据失败', resp.status, errorText)
      appendLog(`获取帖子热度分布数据失败: HTTP ${resp.status} - ${errorText}`, 'error')
      // 显示错误提示
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">数据加载失败，请检查后端服务</div>'
      return
    }

    const data = await resp.json()
    console.log('帖子热度分布数据:', data)

    if (!data.distribution || data.distribution.length === 0) {
      console.warn('没有帖子热度数据')
      appendLog('没有帖子热度数据，请先进行数据采集', 'error')
      // 显示空数据提示
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">暂无数据，请先进行数据采集</div>'
      return
    }

    const chart = echarts.init(chartEl)

    chart.setOption({
      tooltip: {
        trigger: 'item',
        formatter: '{b}: {c} 个帖子 ({d}%)',
        backgroundColor: 'rgba(0, 0, 0, 0.8)',
        borderColor: '#1677ff',
        borderWidth: 1,
        textStyle: {
          color: '#fff'
        }
      },
      legend: {
        orient: 'vertical',
        left: '10px',
        top: 'center',
        textStyle: {
          fontSize: 13
        },
        itemGap: 15
      },
      series: [{
        type: 'pie',
        radius: ['45%', '75%'],
        center: ['60%', '50%'],
        avoidLabelOverlap: true,
        itemStyle: {
          borderRadius: 8,
          borderColor: '#fff',
          borderWidth: 3
        },
        label: {
          show: true,
          formatter: '{d}%',
          fontSize: 13,
          fontWeight: 'bold'
        },
        labelLine: {
          show: true,
          length: 15,
          length2: 10
        },
        emphasis: {
          label: {
            show: true,
            fontSize: 16,
            fontWeight: 'bold'
          },
          itemStyle: {
            shadowBlur: 10,
            shadowOffsetX: 0,
            shadowColor: 'rgba(0, 0, 0, 0.5)'
          }
        },
        data: data.distribution.map((d: any, index: number) => {
          const colors = ['#1677ff', '#52c41a', '#faad14', '#ff4d4f', '#722ed1']
          return {
            value: d.count,
            name: d.range,
            itemStyle: {
              color: colors[index % colors.length]
            }
          }
        })
      }]
    })
  } catch (e) {
    console.error('初始化帖子热度分布图表失败:', e)
  }
}

// 社区活跃度分析
async function initCommunityActivityChart() {
  const chartEl = document.getElementById('community-activity-chart')
  if (!chartEl) return

  try {
    const resp = await fetch('http://localhost:9000/api/stats/community-activity?limit=10')
    if (!resp.ok) {
      const errorText = await resp.text()
      console.error('获取社区活跃度数据失败', resp.status, errorText)
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">数据加载失败</div>'
      return
    }

    const data = await resp.json()
    console.log('社区活跃度数据:', data)

    if (!data.communities || data.communities.length === 0) {
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">暂无数据</div>'
      return
    }

    const chart = echarts.init(chartEl)

    chart.setOption({
      tooltip: {
        trigger: 'axis',
        axisPointer: {
          type: 'shadow'
        }
      },
      legend: {
        data: ['日活跃', '周活跃', '月活跃']
      },
      xAxis: {
        type: 'category',
        data: data.communities.map((c: any) => c.name),
        axisLabel: {
          interval: 0,
          rotate: 30,
          fontSize: 11
        }
      },
      yAxis: {
        type: 'value',
        name: '活跃用户数'
      },
      series: [
        {
          name: '日活跃',
          type: 'bar',
          data: data.communities.map((c: any) => c.activeDay),
          itemStyle: { color: '#1677ff' }
        },
        {
          name: '周活跃',
          type: 'bar',
          data: data.communities.map((c: any) => c.activeWeek),
          itemStyle: { color: '#52c41a' }
        },
        {
          name: '月活跃',
          type: 'bar',
          data: data.communities.map((c: any) => c.activeMonth),
          itemStyle: { color: '#faad14' }
        }
      ],
      grid: {
        left: '60px',
        right: '30px',
        bottom: '80px',
        top: '60px'
      }
    })
  } catch (e) {
    console.error('初始化社区活跃度图表失败:', e)
  }
}

// TOP作者排行榜
async function initTopAuthorsChart() {
  const chartEl = document.getElementById('top-authors-chart')
  if (!chartEl) return

  try {
    const resp = await fetch('http://localhost:9000/api/stats/top-authors?limit=20')
    if (!resp.ok) {
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">数据加载失败</div>'
      return
    }

    const data = await resp.json()
    console.log('TOP作者数据:', data)

    if (!data.authors || data.authors.length === 0) {
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">暂无数据</div>'
      return
    }

    const chart = echarts.init(chartEl)

    chart.setOption({
      tooltip: {
        trigger: 'axis',
        axisPointer: {
          type: 'shadow'
        },
        formatter: function(params: any) {
          const author = data.authors[params[0].dataIndex]
          return `${author.name}<br/>发帖数: ${author.postCount}<br/>平均点赞: ${author.avgScore}<br/>总评论: ${author.totalComments}`
        }
      },
      xAxis: {
        type: 'value',
        name: '发帖数'
      },
      yAxis: {
        type: 'category',
        data: data.authors.map((a: any) => a.name),
        axisLabel: {
          interval: 0,
          fontSize: 11,
          formatter: function(value: string) {
            return value.length > 12 ? value.substring(0, 12) + '...' : value
          }
        }
      },
      series: [{
        data: data.authors.map((a: any) => a.postCount),
        type: 'bar',
        itemStyle: {
          color: {
            type: 'linear',
            x: 0,
            y: 0,
            x2: 1,
            y2: 0,
            colorStops: [{
              offset: 0,
              color: '#722ed1'
            }, {
              offset: 1,
              color: '#d3adf7'
            }]
          }
        },
        label: {
          show: true,
          position: 'right',
          fontSize: 11
        }
      }],
      grid: {
        left: '120px',
        right: '80px',
        bottom: '30px',
        top: '30px'
      }
    })
  } catch (e) {
    console.error('初始化TOP作者图表失败:', e)
  }
}

// 内容类型分析
async function initContentTypeChart() {
  const chartEl = document.getElementById('content-type-chart')
  if (!chartEl) return

  try {
    const resp = await fetch('http://localhost:9000/api/stats/content-type-analysis')
    if (!resp.ok) {
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">数据加载失败</div>'
      return
    }

    const data = await resp.json()
    console.log('内容类型数据:', data)

    if (!data.types || data.types.length === 0) {
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">暂无数据</div>'
      return
    }

    const chart = echarts.init(chartEl)

    chart.setOption({
      tooltip: {
        trigger: 'item',
        formatter: '{b}: {c} ({d}%)'
      },
      legend: {
        orient: 'vertical',
        left: '10px',
        top: 'center'
      },
      series: [{
        type: 'pie',
        radius: ['40%', '70%'],
        center: ['60%', '50%'],
        data: data.types.map((t: any) => ({
          value: t.count,
          name: t.type
        })),
        itemStyle: {
          borderRadius: 8,
          borderColor: '#fff',
          borderWidth: 3
        },
        label: {
          show: true,
          formatter: '{d}%'
        },
        emphasis: {
          itemStyle: {
            shadowBlur: 10,
            shadowOffsetX: 0,
            shadowColor: 'rgba(0, 0, 0, 0.5)'
          }
        }
      }]
    })
  } catch (e) {
    console.error('初始化内容类型图表失败:', e)
  }
}

// 发帖时间热力图
async function initPostingTimeHeatmap() {
  const chartEl = document.getElementById('posting-time-heatmap')
  if (!chartEl) return

  try {
    const resp = await fetch('http://localhost:9000/api/stats/posting-time-heatmap')
    if (!resp.ok) {
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">数据加载失败</div>'
      return
    }

    const data = await resp.json()
    console.log('发帖时间热力图数据:', data)

    if (!data.heatmap || data.heatmap.length === 0) {
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">暂无数据</div>'
      return
    }

    const chart = echarts.init(chartEl)

    const hours = Array.from({length: 24}, (_, i) => i + '时')
    const days = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']

    const heatmapData = data.heatmap.map((item: any) => [
      item.hour,
      item.day - 1,
      item.count
    ])

    chart.setOption({
      tooltip: {
        position: 'top',
        formatter: function(params: any) {
          return `${days[params.value[1]]} ${hours[params.value[0]]}<br/>发帖数: ${params.value[2]}`
        }
      },
      grid: {
        height: '70%',
        top: '10%',
        left: '80px',
        right: '30px'
      },
      xAxis: {
        type: 'category',
        data: hours,
        splitArea: {
          show: true
        },
        axisLabel: {
          fontSize: 11
        }
      },
      yAxis: {
        type: 'category',
        data: days,
        splitArea: {
          show: true
        }
      },
      visualMap: {
        min: 0,
        max: Math.max(...heatmapData.map((d: any) => d[2])),
        calculable: true,
        orient: 'horizontal',
        left: 'center',
        bottom: '5%',
        inRange: {
          color: ['#e0f7fa', '#00bcd4', '#0097a7', '#006064']
        }
      },
      series: [{
        type: 'heatmap',
        data: heatmapData,
        label: {
          show: false
        },
        emphasis: {
          itemStyle: {
            shadowBlur: 10,
            shadowColor: 'rgba(0, 0, 0, 0.5)'
          }
        }
      }]
    })
  } catch (e) {
    console.error('初始化发帖时间热力图失败:', e)
  }
}

// 社区规模分布（气泡图）
async function initCommunitySizeChart() {
  const chartEl = document.getElementById('community-size-chart')
  if (!chartEl) return

  try {
    const resp = await fetch('http://localhost:9000/api/stats/community-size-distribution')
    if (!resp.ok) {
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">数据加载失败</div>'
      return
    }

    const data = await resp.json()
    console.log('社区规模分布数据:', data)

    if (!data.communities || data.communities.length === 0) {
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">暂无数据</div>'
      return
    }

    const chart = echarts.init(chartEl)

    chart.setOption({
      tooltip: {
        formatter: function(params: any) {
          const c = data.communities[params.dataIndex]
          return `${c.name}<br/>订阅者: ${c.subscribers}<br/>帖子数: ${c.posts}<br/>评论数: ${c.comments}`
        }
      },
      xAxis: {
        name: '订阅者数',
        nameLocation: 'middle',
        nameGap: 30,
        type: 'value',
        splitLine: {
          lineStyle: {
            type: 'dashed'
          }
        }
      },
      yAxis: {
        name: '帖子数',
        nameLocation: 'middle',
        nameGap: 40,
        type: 'value',
        splitLine: {
          lineStyle: {
            type: 'dashed'
          }
        }
      },
      series: [{
        type: 'scatter',
        symbolSize: function(data: any) {
          const c = data[2]
          return Math.sqrt(c) / 3 + 5
        },
        data: data.communities.map((c: any) => [c.subscribers, c.posts, c.comments]),
        itemStyle: {
          color: '#1677ff',
          opacity: 0.6
        },
        emphasis: {
          itemStyle: {
            color: '#ff4d4f',
            opacity: 0.8
          }
        }
      }],
      grid: {
        left: '80px',
        right: '30px',
        bottom: '60px',
        top: '30px'
      }
    })
  } catch (e) {
    console.error('初始化社区规模分布图表失败:', e)
  }
}

// 帖子质量分析（点赞率 vs 评论数）
async function initPostQualityChart() {
  const chartEl = document.getElementById('post-quality-chart')
  if (!chartEl) return

  try {
    const resp = await fetch('http://localhost:9000/api/stats/post-quality-analysis')
    if (!resp.ok) {
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">数据加载失败</div>'
      return
    }

    const data = await resp.json()
    console.log('帖子质量分析数据:', data)

    if (!data.quality || data.quality.length === 0) {
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">暂无数据</div>'
      return
    }

    const chart = echarts.init(chartEl)

    // 准备散点图数据：[点赞率, 评论数, 是否置顶]
    const scatterData = data.quality.map((item: any) => ({
      value: [item.likeRate, item.comments],
      itemStyle: {
        color: item.featured ? '#ff4d4f' : '#1677ff',
        opacity: item.featured ? 0.8 : 0.5
      }
    }))

    chart.setOption({
      tooltip: {
        formatter: function(params: any) {
          const likeRate = params.value[0]
          const comments = params.value[1]
          return `点赞率: ${likeRate}%<br/>评论数: ${comments}`
        }
      },
      legend: {
        data: ['普通帖子', '置顶帖子'],
        top: 10
      },
      xAxis: {
        name: '点赞率 (%)',
        nameLocation: 'middle',
        nameGap: 30,
        type: 'value',
        min: 0,
        max: 100,
        splitLine: {
          lineStyle: {
            type: 'dashed'
          }
        }
      },
      yAxis: {
        name: '评论数',
        nameLocation: 'middle',
        nameGap: 40,
        type: 'value',
        splitLine: {
          lineStyle: {
            type: 'dashed'
          }
        }
      },
      series: [
        {
          name: '普通帖子',
          type: 'scatter',
          symbolSize: 8,
          data: scatterData.filter((d: any) => !d.itemStyle.color.includes('ff4d4f')),
          itemStyle: {
            color: '#1677ff',
            opacity: 0.5
          }
        },
        {
          name: '置顶帖子',
          type: 'scatter',
          symbolSize: 12,
          data: scatterData.filter((d: any) => d.itemStyle.color.includes('ff4d4f')),
          itemStyle: {
            color: '#ff4d4f',
            opacity: 0.8
          }
        }
      ],
      grid: {
        left: '80px',
        right: '30px',
        bottom: '60px',
        top: '60px'
      }
    })
  } catch (e) {
    console.error('初始化帖子质量分析图表失败:', e)
  }
}

// 3D 社区数据立体图
async function initCommunity3DChart() {
  const chartEl = document.getElementById('community-3d-chart')
  if (!chartEl) return

  try {
    const resp = await fetch('http://localhost:9000/api/stats/community-size-distribution')
    if (!resp.ok) {
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">数据加载失败</div>'
      return
    }

    const data = await resp.json()
    console.log('3D社区数据:', data)

    if (!data.communities || data.communities.length === 0) {
      chartEl.innerHTML = '<div style="display:flex;align-items:center;justify-content:center;height:100%;color:#999;font-size:14px;">暂无数据</div>'
      return
    }

    const chart = echarts.init(chartEl)

    // 准备 3D 柱状图数据
    const chartData = data.communities.map((c: any, index: number) => [
      index, // X轴：社区索引
      c.subscribers, // Y轴：订阅数
      c.posts // Z轴（高度）：帖子数
    ])

    chart.setOption({
      tooltip: {
        formatter: function(params: any) {
          const c = data.communities[params.value[0]]
          return `${c.name}<br/>订阅者: ${c.subscribers}<br/>帖子数: ${c.posts}<br/>评论数: ${c.comments}`
        }
      },
      visualMap: {
        max: Math.max(...data.communities.map((c: any) => c.posts)),
        inRange: {
          color: ['#313695', '#4575b4', '#74add1', '#abd9e9', '#e0f3f8', '#ffffbf', '#fee090', '#fdae61', '#f46d43', '#d73027', '#a50026']
        }
      },
      xAxis3D: {
        type: 'category',
        data: data.communities.map((c: any) => c.name),
        name: '社区',
        axisLabel: {
          interval: 0,
          rotate: 45,
          fontSize: 10
        }
      },
      yAxis3D: {
        type: 'value',
        name: '订阅者数'
      },
      zAxis3D: {
        type: 'value',
        name: '帖子数'
      },
      grid3D: {
        boxWidth: 300,
        boxDepth: 120,
        left: 0,
        right: 0,
        top: 20,
        bottom: 50,
        viewControl: {
          projection: 'perspective',
          autoRotate: true,
          autoRotateSpeed: 5,
          distance: 280,
          alpha: 30,
          beta: 40
        },
        light: {
          main: {
            intensity: 1.2,
            shadow: true
          },
          ambient: {
            intensity: 0.3
          }
        }
      },
      series: [{
        type: 'bar3D',
        data: chartData,
        shading: 'lambert',
        label: {
          show: false
        },
        emphasis: {
          label: {
            show: false
          },
          itemStyle: {
            color: '#ff4d4f'
          }
        }
      }]
    })
  } catch (e) {
    console.error('初始化3D社区图表失败:', e)
  }
}

// 逐条显示数据的动画函数
async function displayItemsOneByOne(container: HTMLElement, items: any[], renderItem: (item: any, index: number) => string, delay: number = 100) {
  container.innerHTML = ''

  for (let i = 0; i < items.length; i++) {
    const itemHtml = renderItem(items[i], i)
    const wrapper = document.createElement('div')
    wrapper.innerHTML = itemHtml
    const itemEl = wrapper.firstElementChild as HTMLElement
    if (itemEl) {
      itemEl.style.opacity = '0'
      itemEl.style.transform = 'translateX(-20px)'
      container.appendChild(itemEl)

      // 触发动画
      await new Promise(resolve => setTimeout(resolve, delay))
      itemEl.style.transition = 'all 0.3s ease-out'
      itemEl.style.opacity = '1'
      itemEl.style.transform = 'translateX(0)'

      // 滚动到最新项
      container.scrollTop = container.scrollHeight
    }
  }
}

// 数据查询功能
function setupDataQuery() {
  const btnQueryCommunities = document.getElementById('btn-query-communities')
  const btnQueryPosts = document.getElementById('btn-query-posts')

  if (btnQueryCommunities) {
    btnQueryCommunities.addEventListener('click', async () => {
      const limitInput = document.getElementById('community-query-limit') as HTMLInputElement
      const limit = parseInt(limitInput.value) || 20
      const resultDiv = document.getElementById('community-query-result')

      if (!resultDiv) return

      btnQueryCommunities.setAttribute('disabled', 'true')
      resultDiv.innerHTML = '<div style="text-align:center;padding:20px;color:#999;">查询中...</div>'

      try {
        const resp = await fetch(`http://localhost:9000/api/stats/query-communities?limit=${limit}`)
        if (!resp.ok) {
          resultDiv.innerHTML = `<div style="color:#ff4d4f;padding:20px;">查询失败: HTTP ${resp.status}</div>`
          return
        }

        const data = await resp.json()
        const communities = data.communities || []

        if (communities.length === 0) {
          resultDiv.innerHTML = '<div style="text-align:center;padding:20px;color:#999;">暂无数据</div>'
        } else {
          await displayItemsOneByOne(resultDiv, communities, (community, index) => `
            <div class="query-item">
              <div class="query-item-header">
                <span class="query-item-index">#${index + 1}</span>
                <span class="query-item-title">${community.name || '未知社区'}</span>
              </div>
              <div class="query-item-body">
                <div class="query-item-field"><span class="field-label">ID:</span> ${community.id}</div>
                <div class="query-item-field"><span class="field-label">标题:</span> ${community.title || '-'}</div>
                <div class="query-item-field"><span class="field-label">订阅数:</span> ${community.subscribers?.toLocaleString() || 0}</div>
                <div class="query-item-field"><span class="field-label">帖子数:</span> ${community.posts || 0}</div>
              </div>
            </div>
          `, 80)
        }

        appendLog(`查询了 ${communities.length} 条社区数据`, 'info')
      } catch (e) {
        console.error('查询社区数据失败:', e)
        resultDiv.innerHTML = '<div style="color:#ff4d4f;padding:20px;">查询失败，请检查后端服务</div>'
      } finally {
        btnQueryCommunities.removeAttribute('disabled')
      }
    })
  }

  if (btnQueryPosts) {
    btnQueryPosts.addEventListener('click', async () => {
      const limitInput = document.getElementById('post-query-limit') as HTMLInputElement
      const limit = parseInt(limitInput.value) || 20
      const resultDiv = document.getElementById('post-query-result')

      if (!resultDiv) return

      btnQueryPosts.setAttribute('disabled', 'true')
      resultDiv.innerHTML = '<div style="text-align:center;padding:20px;color:#999;">查询中...</div>'

      try {
        const resp = await fetch(`http://localhost:9000/api/stats/query-posts?limit=${limit}`)
        if (!resp.ok) {
          resultDiv.innerHTML = `<div style="color:#ff4d4f;padding:20px;">查询失败: HTTP ${resp.status}</div>`
          return
        }

        const data = await resp.json()
        const posts = data.posts || []

        if (posts.length === 0) {
          resultDiv.innerHTML = '<div style="text-align:center;padding:20px;color:#999;">暂无数据</div>'
        } else {
          await displayItemsOneByOne(resultDiv, posts, (post, index) => `
            <div class="query-item">
              <div class="query-item-header">
                <span class="query-item-index">#${index + 1}</span>
                <span class="query-item-title">${post.title || '无标题'}</span>
              </div>
              <div class="query-item-body">
                <div class="query-item-field"><span class="field-label">ID:</span> ${post.id}</div>
                <div class="query-item-field"><span class="field-label">作者:</span> ${post.author_name || '匿名'}</div>
                <div class="query-item-field"><span class="field-label">社区:</span> ${post.community_name || '-'}</div>
                <div class="query-item-field"><span class="field-label">点赞:</span> ${post.score || 0}</div>
                <div class="query-item-field"><span class="field-label">评论:</span> ${post.comments || 0}</div>
              </div>
            </div>
          `, 80)
        }

        appendLog(`查询了 ${posts.length} 条帖子数据`, 'info')
      } catch (e) {
        console.error('查询帖子数据失败:', e)
        resultDiv.innerHTML = '<div style="color:#ff4d4f;padding:20px;">查询失败，请检查后端服务</div>'
      } finally {
        btnQueryPosts.removeAttribute('disabled')
      }
    })
  }
}

document.addEventListener('DOMContentLoaded', () => {
  setupTabs()
  setupControlPanel()
  setupChartRefresh()
  setupDataQuery()
})
